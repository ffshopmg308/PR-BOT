package com.example.service

import android.content.Context
import android.graphics.Bitmap
import com.example.data.local.BotLogEntity
import com.example.data.local.PrBotDatabase
import com.example.data.local.TaskHistoryEntity
import com.example.data.preferences.BotSettings
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.PrBotRepository
import com.example.domain.model.AccessibilityElementSnapshot
import com.example.domain.model.BotCommand
import com.example.domain.model.BotState
import com.example.domain.model.BoundingRect
import com.example.domain.model.ButtonShape
import com.example.domain.model.DetectionSource
import com.example.domain.model.OcrBlock
import com.example.domain.model.OcrResult
import com.example.domain.model.ProfileFollowState
import com.example.domain.model.RecognitionMatch
import com.example.domain.model.ScreenSnapshot
import com.example.domain.model.TaskItem
import com.example.domain.model.VisualButtonCandidate
import com.example.domain.model.VisualColorTone
import com.example.engine.browser.BrowserLaunchResult
import com.example.engine.browser.BrowserManager
import com.example.engine.browser.InstalledBrowser
import com.example.engine.browser.LocalDemoServer
import com.example.engine.ocr.MlKitOcrEngine
import com.example.engine.ocr.OcrEngine
import com.example.engine.performance.DeviceTelemetry
import com.example.engine.performance.DeviceTelemetryMonitor
import com.example.engine.recognition.HybridRecognitionEngine
import com.example.engine.recognition.ProfileVerificationEngine
import com.example.engine.recognition.RuleRepository
import com.example.engine.recognition.SnapshotStabilityGuard
import com.example.engine.statemachine.BotStateMachine
import com.example.engine.statemachine.StateMachineSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class LiveActivityInsight(
    val recognizedTextPreview: String = "En attente d'analyse...",
    val decisionSummary: String = "Aucune décision prise",
    val confidence: Float = 0f,
    val lastVerificationSummary: String = "Aucune vérification effectuée",
    val profileFollowState: ProfileFollowState = ProfileFollowState.UNKNOWN,
    val detectedDomain: String = "—",
    val lastCaptureError: String? = null
)

class BotCoordinator private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db = PrBotDatabase.getInstance(appContext)
    val settingsRepository = SettingsRepository(appContext)
    val repository = PrBotRepository(db.taskHistoryDao(), db.verificationDao(), db.botLogDao())
    val browserManager = BrowserManager(appContext)
    val telemetryMonitor = DeviceTelemetryMonitor(appContext)
    val localDemoServer = LocalDemoServer()

    private val ocrEngine: OcrEngine = MlKitOcrEngine()
    private val rulesConfig = RuleRepository.loadFromAssets(appContext)
    private val recognitionEngine = HybridRecognitionEngine(rulesConfig)
    private val profileVerificationEngine = ProfileVerificationEngine()
    private val stabilityGuard = SnapshotStabilityGuard()
    private val stateMachine = BotStateMachine()

    private val _settings = MutableStateFlow(BotSettings())
    val settings: StateFlow<BotSettings> = _settings.asStateFlow()

    private val _machineState = MutableStateFlow(stateMachine.current())
    val machineState: StateFlow<StateMachineSnapshot> = _machineState.asStateFlow()

    private val _activityInsight = MutableStateFlow(LiveActivityInsight())
    val activityInsight: StateFlow<LiveActivityInsight> = _activityInsight.asStateFlow()

    private val _accessibilityEnabled = MutableStateFlow(PrBotAccessibilityService.isServiceEnabled(appContext))
    val accessibilityEnabled: StateFlow<Boolean> = _accessibilityEnabled.asStateFlow()

    private val _installedBrowsers = MutableStateFlow<List<InstalledBrowser>>(emptyList())
    val installedBrowsers: StateFlow<List<InstalledBrowser>> = _installedBrowsers.asStateFlow()

    private val _telemetry = MutableStateFlow(telemetryMonitor.snapshot(_settings.value.performanceMode))
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val _demoServerUrl = MutableStateFlow<String?>(null)
    val demoServerUrl: StateFlow<String?> = _demoServerUrl.asStateFlow()

    private val _pendingHumanConfirmation = MutableStateFlow<RecognitionMatch?>(null)
    val pendingHumanConfirmation: StateFlow<RecognitionMatch?> = _pendingHumanConfirmation.asStateFlow()

    val historyFlow: StateFlow<List<TaskHistoryEntity>> = repository.historyFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    val logsFlow: StateFlow<List<BotLogEntity>> = repository.logsFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    @Volatile
    private var lastOcrTimestampMs: Long = 0L
    @Volatile
    private var lastRecordedUnavailableKey: String? = null
    private var tickerJob: Job? = null

    init {
        refreshDiagnostics()
        scope.launch {
            val initialTotal = repository.totalConfirmedFlow.first()
            val initialSettings = settingsRepository.settingsFlow.first()
            stateMachine.configure(
                taskCap = initialSettings.taskCap,
                pauseDurationMinutes = initialSettings.pauseDurationMinutes,
                counterMode = initialSettings.counterMode,
                totalConfirmedAllTime = initialTotal,
                persistedSessionCount = initialSettings.persistedSessionCount,
                wasInterrupted = initialSettings.sessionWasRunning
            )
            _machineState.value = stateMachine.current()

            settingsRepository.settingsFlow.collect { latest ->
                _settings.value = latest
                val totalNow = repository.totalConfirmedFlow.first()
                stateMachine.configure(
                    taskCap = latest.taskCap,
                    pauseDurationMinutes = latest.pauseDurationMinutes,
                    counterMode = latest.counterMode,
                    totalConfirmedAllTime = totalNow,
                    persistedSessionCount = latest.persistedSessionCount,
                    wasInterrupted = false
                )
                _machineState.value = stateMachine.current()
                _telemetry.value = telemetryMonitor.snapshot(latest.performanceMode)
            }
        }
        startTicker()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val previous = stateMachine.current()
                val updated = stateMachine.checkTimeout()
                _machineState.value = updated
                if (previous.state != BotState.RECOVERY && updated.state == BotState.RECOVERY) {
                    stabilityGuard.resetAll()
                    repository.addLog("WARN", "RECOVERY", updated.lastReason)
                    if (previous.state == BotState.BROWSER_OPENING) {
                        openTargetInBrowser(_settings.value.targetSiteUrl)
                    }
                }
            }
        }
    }

    fun refreshDiagnostics() {
        _accessibilityEnabled.value = PrBotAccessibilityService.isServiceEnabled(appContext)
        _installedBrowsers.value = browserManager.getInstalledBrowsers()
        _telemetry.value = telemetryMonitor.snapshot(_settings.value.performanceMode)
    }

    fun onAccessibilityStatusChanged(enabled: Boolean) {
        _accessibilityEnabled.value = enabled
        scope.launch {
            repository.addLog(
                level = if (enabled) "INFO" else "WARN",
                category = "ACCESSIBILITY",
                message = if (enabled) "Service d'accessibilité connecté." else "Service d'accessibilité désactivé ou interrompu."
            )
        }
    }

    fun recordCaptureError(error: String) {
        _activityInsight.value = _activityInsight.value.copy(lastCaptureError = error)
        scope.launch {
            repository.addLog("WARN", "CAPTURE", error)
        }
    }

    fun currentAnalysisIntervalMs(): Long {
        return _telemetry.value.schedule.analysisIntervalMs
    }

    fun shouldRunOcrNow(): Boolean {
        val now = System.currentTimeMillis()
        return (now - lastOcrTimestampMs) >= _telemetry.value.schedule.ocrIntervalMs
    }

    fun dispatchCommand(command: BotCommand) {
        scope.launch {
            repository.addLog("INFO", "COMMAND", "Commande reçue: ${command.name}")
            val next = stateMachine.executeCommand(command)
            _machineState.value = next

            when (command) {
                BotCommand.START -> {
                    settingsRepository.updateSessionRuntime(next.progress.confirmedTasks, true)
                    PrBotForegroundService.startOrUpdate(
                        appContext,
                        "PR Bot · ${next.state.labelFr}",
                        "Progression: ${next.progress.confirmedTasks}/${next.progress.taskCap}"
                    )
                    openTargetInBrowser(_settings.value.targetSiteUrl)
                }

                BotCommand.PAUSE -> {
                    stabilityGuard.resetAll()
                    settingsRepository.updateSessionRuntime(next.progress.confirmedTasks, false)
                    PrBotForegroundService.startOrUpdate(
                        appContext,
                        "PR Bot en pause",
                        "Compteur: ${next.progress.confirmedTasks}/${next.progress.taskCap}"
                    )
                }

                BotCommand.RESUME -> {
                    stabilityGuard.resetAll()
                    settingsRepository.updateSessionRuntime(next.progress.confirmedTasks, true)
                }

                BotCommand.STOP, BotCommand.RESTART_SESSION, BotCommand.CLEAR_SESSION_DATA -> {
                    _pendingHumanConfirmation.value = null
                    stabilityGuard.resetAll()
                    lastRecordedUnavailableKey = null
                    settingsRepository.updateSessionRuntime(next.progress.confirmedTasks, false)
                    PrBotForegroundService.stop(appContext)
                }

                else -> Unit
            }
        }
    }

    fun resolveRecoveryPrompt(resumePrevious: Boolean) {
        val next = stateMachine.applyInterruptedRecoveryChoice(resumePrevious)
        _machineState.value = next
        scope.launch {
            settingsRepository.updateSessionRuntime(next.progress.confirmedTasks, false)
            repository.addLog("INFO", "RECOVERY", next.lastReason)
        }
    }

    fun startLocalDemoAndOpen(): String {
        val port = localDemoServer.start(scope)
        val url = "http://127.0.0.1:$port/tasks"
        _demoServerUrl.value = url
        openTargetInBrowser(url)
        return url
    }

    fun openTargetInBrowser(url: String) {
        val preferred = _settings.value.selectedBrowserPackage
        val result = browserManager.openUrl(url, preferred)
        scope.launch {
            when (result) {
                is BrowserLaunchResult.Launched -> {
                    repository.addLog("INFO", "BROWSER", "Ouvert dans ${result.browserName}: ${result.url}")
                }
                is BrowserLaunchResult.FallbackLaunched -> {
                    repository.addLog("WARN", "BROWSER", "Navigateur ${result.requestedPackage} absent, bascule vers ${result.fallbackName}")
                }
                is BrowserLaunchResult.LoopPrevented -> {
                    repository.addLog("WARN", "BROWSER", "Boucle d'ouverture évitée pour ${result.url}")
                }
                is BrowserLaunchResult.NoBrowserAvailable -> {
                    stateMachine.safeStop(result.reason, BotState.NAVIGATION_ERROR)
                    _machineState.value = stateMachine.current()
                    repository.addLog("ERROR", "BROWSER", result.reason)
                }
            }
        }
    }

    suspend fun onLiveScreenData(
        packageName: String,
        domainOrUrl: String,
        nodes: List<AccessibilityElementSnapshot>,
        screenshotBitmap: Bitmap?
    ) {
        val currentState = stateMachine.current()
        if (!currentState.progress.sessionActive && currentState.state == BotState.IDLE) return

        val ocrResult: OcrResult? = if (screenshotBitmap != null) {
            lastOcrTimestampMs = System.currentTimeMillis()
            val res = ocrEngine.recognize(screenshotBitmap, _telemetry.value.schedule.imageScaleFactor)
            telemetryMonitor.recordOcrDuration(res.durationMs)
            screenshotBitmap.recycle()
            res
        } else {
            null
        }

        val snapshot = ScreenSnapshot(
            packageName = packageName,
            domainOrUrl = domainOrUrl,
            accessibilityElements = nodes,
            ocrResult = ocrResult
        )
        processSnapshot(snapshot)
    }

    suspend fun processSnapshot(snapshot: ScreenSnapshot) {
        val current = stateMachine.current()
        val match = recognitionEngine.analyze(
            snapshot = snapshot,
            previousState = current.state,
            operatingMode = _settings.value.operatingMode,
            minConfidenceOverride = _settings.value.ocrConfidenceThreshold
        )

        // Keep the active task target @handle synchronized when viewing pr.social/tasks modals
        val detectedHandle = match.detectedHandle
        if (!detectedHandle.isNullOrBlank() &&
            (snapshot.domainOrUrl.contains("pr.social", ignoreCase = true) ||
                snapshot.domainOrUrl.contains("127.0.0.1") ||
                snapshot.domainOrUrl.contains("localhost")) &&
            match.detectedState in setOf(
                BotState.TASK_AVAILABLE,
                BotState.TASK_IN_PROGRESS,
                BotState.TASK_DETAILS,
                BotState.PAGE_LOADING,
                BotState.ACTION_VERIFYING
            )
        ) {
            stateMachine.trackActiveTaskHandle(detectedHandle, snapshot.domainOrUrl)
        }

        val expectedHandle = stateMachine.current().currentTask?.targetHandle ?: detectedHandle.orEmpty()
        val confirmedHandles = repository.getConfirmedHandles()
        val verification = if (expectedHandle.isNotBlank() &&
            match.detectedState in setOf(BotState.ACTION_REQUIRES_CONFIRMATION, BotState.TASK_ALREADY_DONE)
        ) {
            profileVerificationEngine.verify(
                expectedHandle = expectedHandle,
                snapshot = snapshot,
                recognition = match,
                previouslyConfirmedHandles = confirmedHandles
            )
        } else {
            null
        }

        val previewText = buildString {
            val ocrText = snapshot.ocrResult?.fullText.orEmpty().trim()
            if (ocrText.isNotEmpty()) {
                append(ocrText.take(240))
            } else {
                append(snapshot.accessibilityElements.take(6).joinToString(" · ") { it.text.ifBlank { it.contentDescription } })
            }
        }.ifBlank { "Aucun texte extrait" }

        _activityInsight.value = _activityInsight.value.copy(
            recognizedTextPreview = previewText,
            decisionSummary = match.decisionReason,
            confidence = match.confidence,
            lastVerificationSummary = verification?.summaryFr ?: match.evidence.joinToString(" | "),
            profileFollowState = verification?.followState ?: match.profileFollowState,
            detectedDomain = snapshot.domainOrUrl.ifBlank { snapshot.packageName }
        )

        if (_settings.value.detailedLogging) {
            repository.addLog(
                level = if (match.detectedState.isTerminalOrSafeStop) "WARN" else "INFO",
                category = "RECOGNITION",
                message = "${match.ruleName} -> ${match.detectedState.name}: ${match.decisionReason}",
                confidence = match.confidence
            )
        }

        // Check ambiguous profile or unavailable profile
        if (verification != null && (verification.isProfileUnavailable || verification.isErrorPage || !verification.handleMatches)) {
            val safe = stateMachine.safeStop(verification.summaryFr, BotState.STOPPED)
            _machineState.value = safe
            PrBotForegroundService.showAlertNotification(
                appContext,
                "PR Bot · Profil non conforme",
                verification.summaryFr,
                withConfirmActions = false
            )
            repository.recordTaskResult(
                taskTitle = current.currentTask?.taskType ?: "Vérification profil",
                targetHandle = expectedHandle.ifBlank { "inconnu" },
                resultStatus = if (verification.isProfileUnavailable) "UNAVAILABLE" else "AMBIGUOUS",
                durationMs = System.currentTimeMillis() - current.stateEnteredAtMs,
                failureReason = verification.summaryFr,
                domain = snapshot.domainOrUrl
            )
            return
        }

        // Handle confirmed completion after verification without ever double-counting
        if (match.detectedState == BotState.ACTION_CONFIRMED &&
            current.state in setOf(BotState.ACTION_VERIFYING, BotState.TASK_IN_PROGRESS, BotState.ACTION_EXECUTED)
        ) {
            val confirmed = stateMachine.confirmTaskCompleted("Confirmation visuelle (${match.matchedText})")
            _machineState.value = confirmed
            stabilityGuard.resetAll()
            PrBotForegroundService.clearAlertNotification(appContext)
            if (confirmed.progress.sessionActive) {
                PrBotForegroundService.startOrUpdate(
                    appContext,
                    "PR Bot · ${confirmed.state.labelFr}",
                    "Confirmées : ${confirmed.progress.confirmedTasks}/${confirmed.progress.taskCap}"
                )
            }
            settingsRepository.updateSessionRuntime(confirmed.progress.confirmedTasks, confirmed.progress.sessionActive)
            repository.recordTaskResult(
                taskTitle = current.currentTask?.taskType ?: "Abonnement",
                targetHandle = expectedHandle.ifBlank { "@cible" },
                resultStatus = "CONFIRMED",
                durationMs = (System.currentTimeMillis() - current.stateEnteredAtMs).coerceAtLeast(0L),
                confirmationProof = match.decisionReason,
                domain = snapshot.domainOrUrl
            )
            repository.addLog("INFO", "TASK", "Tâche confirmée (${confirmed.progress.confirmedTasks}/${confirmed.progress.taskCap})")
            return
        }

        // Record unavailable task once without incrementing session counter
        if (match.detectedState == BotState.TASK_UNAVAILABLE) {
            val unavailKey = "${expectedHandle}_${match.matchedText}"
            if (lastRecordedUnavailableKey != unavailKey) {
                lastRecordedUnavailableKey = unavailKey
                repository.recordTaskResult(
                    taskTitle = current.currentTask?.taskType ?: "Tâche indisponible",
                    targetHandle = expectedHandle.ifBlank { "inconnu" },
                    resultStatus = "UNAVAILABLE",
                    durationMs = (System.currentTimeMillis() - current.stateEnteredAtMs).coerceAtLeast(0L),
                    failureReason = "Toutes les places sont prises",
                    domain = snapshot.domainOrUrl
                )
            }
        } else if (match.detectedState == BotState.TASK_LIST || match.detectedState == BotState.TASK_AVAILABLE) {
            lastRecordedUnavailableKey = null
        }

        val next = stateMachine.onRecognitionState(
            detectedState = match.detectedState,
            reason = match.decisionReason,
            requiresHumanConfirmation = match.requiresHumanConfirmation
        )
        _machineState.value = next

        if (next.progress.sessionActive && next.state != current.state) {
            val handleLabel = expectedHandle.ifBlank { snapshot.domainOrUrl.ifBlank { "Site cible" } }
            PrBotForegroundService.startOrUpdate(
                appContext,
                "PR Bot · ${next.state.labelFr}",
                "$handleLabel · ${next.progress.confirmedTasks}/${next.progress.taskCap}"
            )
        }

        val autoActionEligible = !match.requiresHumanConfirmation &&
            _settings.value.operatingMode == com.example.domain.model.OperatingMode.AUTHORIZED_AUTO &&
            match.targetCandidate != null &&
            match.detectedState in setOf(BotState.TASK_AVAILABLE, BotState.TASK_UNAVAILABLE, BotState.TASK_IN_PROGRESS) &&
            match.ruleName != "TASK_CANCEL_CONFIRM_DIALOG"

        if (match.requiresHumanConfirmation && match.targetCandidate != null) {
            stabilityGuard.resetAll()
            _pendingHumanConfirmation.value = match
            if (next.state != current.state) {
                PrBotForegroundService.showAlertNotification(
                    appContext,
                    "PR Bot · Validation (${expectedHandle.ifBlank { match.matchedText }})",
                    match.decisionReason,
                    withConfirmActions = true
                )
            }
        } else if (next.state != current.state && next.state in setOf(
                BotState.TASK_ALREADY_DONE,
                BotState.CAPTCHA_OR_SECURITY_CHECK,
                BotState.LOGIN_REQUIRED,
                BotState.SESSION_EXPIRED,
                BotState.PAUSED
            )
        ) {
            PrBotForegroundService.showAlertNotification(
                appContext,
                "PR Bot · ${next.state.labelFr}",
                match.decisionReason,
                withConfirmActions = false
            )
        } else if (autoActionEligible) {
            val verdict = stabilityGuard.evaluate(match)
            if (!verdict.isStable) {
                _activityInsight.value = _activityInsight.value.copy(decisionSummary = verdict.reasonFr)
                return
            }
            val candidate = match.targetCandidate
            val clicked = PrBotAccessibilityService.instance?.performClickAtBounds(candidate.bounds) ?: false
            if (clicked) {
                stabilityGuard.recordClick(match)
                _machineState.value = if (match.detectedState == BotState.TASK_IN_PROGRESS) {
                    stateMachine.beginVerification()
                } else {
                    stateMachine.markActionSent(candidate.label)
                }
                repository.addLog("INFO", "ACTION", "Action stabilisée exécutée sur \"${candidate.label}\"")
            }
        }
    }

    fun confirmHumanAction(approved: Boolean) {
        val pending = _pendingHumanConfirmation.value
        _pendingHumanConfirmation.value = null
        scope.launch {
            if (!approved || pending == null) {
                stateMachine.safeStop("Action annulée par l'utilisateur", BotState.PAUSED)
                _machineState.value = stateMachine.current()
                repository.addLog("INFO", "CONFIRMATION", "Validation humaine refusée — mise en pause sûre.")
                return@launch
            }
            val clicked = pending.targetCandidate?.let {
                PrBotAccessibilityService.instance?.performClickAtBounds(it.bounds)
            } ?: false
            stateMachine.markActionSent("Validation humaine: ${pending.matchedText} (clic=$clicked)")
            _machineState.value = stateMachine.current()
            repository.addLog("INFO", "CONFIRMATION", "Action validée par l'utilisateur pour ${pending.matchedText}")
        }
    }

    /**
     * Runs built-in realistic screenshot scenarios through the real HybridRecognitionEngine,
     * ProfileVerificationEngine, and BotStateMachine so users can test every screenshot flow
     * transparently inside the app.
     */
    fun runScreenshotScenario(scenarioId: String) {
        scope.launch {
            val task = TaskItem(
                id = "demo_${scenarioId}",
                platform = "Instagram",
                taskType = "Abonnement sur Instagram",
                targetHandle = "@camerndlaz",
                rewardText = "$0.002",
                remainingSpots = 1968,
                profileUrl = "https://www.instagram.com/camerndlaz"
            )
            when (scenarioId) {
                "list" -> {
                    stateMachine.executeCommand(BotCommand.START)
                    processSnapshot(
                        ScreenSnapshot(
                            packageName = "com.brave.browser",
                            domainOrUrl = "pr.social/tasks",
                            accessibilityElements = listOf(
                                AccessibilityElementSnapshot("1", "Tâches", "", "TextView", "", false, true, true, BoundingRect(40, 120, 220, 180)),
                                AccessibilityElementSnapshot("2", "Abonnement sur Instagram", "", "TextView", "", true, true, true, BoundingRect(40, 620, 720, 720)),
                                AccessibilityElementSnapshot("3", "@camerndlaz · places : 1,968", "", "TextView", "", false, true, true, BoundingRect(40, 720, 640, 780)),
                                AccessibilityElementSnapshot("4", "Les mieux payées", "", "TextView", "", false, true, true, BoundingRect(520, 380, 960, 440))
                            ),
                            ocrResult = OcrResult("Tâches Instagram 56 tâches Les mieux payées @camerndlaz places : 1,968", emptyList(), 0.93f, 28L)
                        )
                    )
                }

                "countdown" -> {
                    stateMachine.selectTask(task)
                    processSnapshot(
                        ScreenSnapshot(
                            packageName = "com.brave.browser",
                            domainOrUrl = "pr.social/tasks",
                            accessibilityElements = listOf(
                                AccessibilityElementSnapshot("1", "RÉCOMPENSE", "", "TextView", "", false, true, true, BoundingRect(40, 700, 300, 760)),
                                AccessibilityElementSnapshot("2", "Commencer dans 2s", "", "Button", "", false, false, true, BoundingRect(40, 1980, 1040, 2120))
                            ),
                            ocrResult = OcrResult("Abonnement sur Instagram @jonasbellachristine RÉCOMPENSE COMPTE Commencer dans 2s", emptyList(), 0.91f, 24L),
                            visualCandidates = listOf(
                                VisualButtonCandidate("Commencer dans 2s", BoundingRect(40, 1980, 1040, 2120), ButtonShape.WIDE_PILL, VisualColorTone.DARK_MUTED_OR_DONE, isEnabled = false, isClickable = false, source = DetectionSource.VISUAL_FUSED)
                            )
                        )
                    )
                }

                "taken" -> {
                    stateMachine.selectTask(task)
                    processSnapshot(
                        ScreenSnapshot(
                            packageName = "com.brave.browser",
                            domainOrUrl = "pr.social/tasks",
                            accessibilityElements = listOf(
                                AccessibilityElementSnapshot("1", "Toutes les places sont prises", "", "TextView", "", false, true, true, BoundingRect(40, 1750, 1000, 1840)),
                                AccessibilityElementSnapshot("2", "Tâche suivante →", "", "Button", "", true, true, true, BoundingRect(40, 1980, 1040, 2120))
                            ),
                            ocrResult = OcrResult("Toutes les places sont prises Quelqu'un vient de prendre la dernière place. Tâche suivante", emptyList(), 0.94f, 22L),
                            visualCandidates = listOf(
                                VisualButtonCandidate("Tâche suivante →", BoundingRect(40, 1980, 1040, 2120), ButtonShape.WIDE_PILL, VisualColorTone.ORANGE_PRIMARY, isEnabled = true, isClickable = true, source = DetectionSource.VISUAL_FUSED)
                            )
                        )
                    )
                    repository.recordTaskResult("Abonnement sur Instagram", "@jonasbellachristine", "UNAVAILABLE", 420L, "Toutes les places sont prises", domain = "pr.social/tasks")
                }

                "profile_not_followed" -> {
                    stateMachine.selectTask(task)
                    processSnapshot(
                        ScreenSnapshot(
                            packageName = "com.instagram.android",
                            domainOrUrl = "instagram.com/camerndlaz",
                            accessibilityElements = listOf(
                                AccessibilityElementSnapshot("1", "camerndlaz", "", "TextView", "", false, true, true, BoundingRect(120, 120, 460, 180)),
                                AccessibilityElementSnapshot("2", "S’abonner", "", "Button", "", true, true, true, BoundingRect(48, 860, 480, 960)),
                                AccessibilityElementSnapshot("3", "Envoyer un message", "", "Button", "", true, true, true, BoundingRect(500, 860, 920, 960)),
                                AccessibilityElementSnapshot("4", "Comptes à découvrir", "", "TextView", "", false, true, true, BoundingRect(40, 1040, 500, 1100)),
                                AccessibilityElementSnapshot("5", "S’abonner", "", "Button", "", true, true, true, BoundingRect(80, 1520, 420, 1600), ancestorTexts = listOf("Comptes à découvrir"))
                            ),
                            ocrResult = OcrResult("camerndlaz 8 publications 2 k abonnés S'abonner Envoyer un message Comptes à découvrir", listOf(OcrBlock("S'abonner", 0.96f, BoundingRect(48, 860, 480, 960))), 0.95f, 31L),
                            visualCandidates = listOf(
                                VisualButtonCandidate("S’abonner", BoundingRect(48, 860, 480, 960), ButtonShape.ROUNDED_RECT, VisualColorTone.BLUE_ACTION, isEnabled = true, isClickable = true, isInsideExcludedContainer = false, source = DetectionSource.VISUAL_FUSED),
                                VisualButtonCandidate("S’abonner", BoundingRect(80, 1520, 420, 1600), ButtonShape.ROUNDED_RECT, VisualColorTone.BLUE_ACTION, isEnabled = true, isClickable = true, isInsideExcludedContainer = true, source = DetectionSource.VISUAL_FUSED)
                            )
                        )
                    )
                }

                "profile_already_followed" -> {
                    stateMachine.selectTask(task)
                    processSnapshot(
                        ScreenSnapshot(
                            packageName = "com.instagram.android",
                            domainOrUrl = "instagram.com/camerndlaz",
                            accessibilityElements = listOf(
                                AccessibilityElementSnapshot("1", "camerndlaz", "", "TextView", "", false, true, true, BoundingRect(120, 120, 460, 180)),
                                AccessibilityElementSnapshot("2", "Abonné ⌄", "", "Button", "", true, true, true, BoundingRect(48, 860, 480, 960)),
                                AccessibilityElementSnapshot("3", "Envoyer un message", "", "Button", "", true, true, true, BoundingRect(500, 860, 920, 960)),
                                AccessibilityElementSnapshot("4", "Comptes à découvrir", "", "TextView", "", false, true, true, BoundingRect(40, 1040, 500, 1100)),
                                AccessibilityElementSnapshot("5", "S’abonner", "", "Button", "", true, true, true, BoundingRect(80, 1520, 420, 1600), ancestorTexts = listOf("Comptes à découvrir"))
                            ),
                            ocrResult = OcrResult("camerndlaz Abonné Envoyer un message Comptes à découvrir S'abonner", listOf(OcrBlock("Abonné", 0.94f, BoundingRect(48, 860, 480, 960))), 0.94f, 29L),
                            visualCandidates = listOf(
                                VisualButtonCandidate("Abonné ⌄", BoundingRect(48, 860, 480, 960), ButtonShape.ROUNDED_RECT, VisualColorTone.DARK_MUTED_OR_DONE, isEnabled = true, isClickable = true, isInsideExcludedContainer = false, source = DetectionSource.VISUAL_FUSED),
                                VisualButtonCandidate("S’abonner", BoundingRect(80, 1520, 420, 1600), ButtonShape.ROUNDED_RECT, VisualColorTone.BLUE_ACTION, isEnabled = true, isClickable = true, isInsideExcludedContainer = true, source = DetectionSource.VISUAL_FUSED)
                            )
                        )
                    )
                }

                "verify_confirm" -> {
                    stateMachine.selectTask(task)
                    stateMachine.beginVerification()
                    val confirmed = stateMachine.confirmTaskCompleted("Retour liste + solde vérifié")
                    _machineState.value = confirmed
                    settingsRepository.updateSessionRuntime(confirmed.progress.confirmedTasks, confirmed.progress.sessionActive)
                    repository.recordTaskResult(
                        taskTitle = "Abonnement sur Instagram",
                        targetHandle = "@camerndlaz",
                        resultStatus = "CONFIRMED",
                        durationMs = 1850L,
                        confirmationProof = "Transition Vérifier mon abonnement -> Vérification... -> Tâche terminée",
                        domain = "pr.social/tasks"
                    )
                    repository.addLog("INFO", "TASK", "Tâche confirmée (${confirmed.progress.confirmedTasks}/${confirmed.progress.taskCap})")
                }

                "hourly_limit" -> {
                    processSnapshot(
                        ScreenSnapshot(
                            packageName = "com.brave.browser",
                            domainOrUrl = "pr.social/tasks",
                            accessibilityElements = listOf(
                                AccessibilityElementSnapshot("1", "Une pause pour protéger vos comptes", "", "TextView", "", false, true, true, BoundingRect(80, 620, 980, 720)),
                                AccessibilityElementSnapshot("2", "Limite horaire atteinte: 50.", "", "TextView", "", false, true, true, BoundingRect(120, 1080, 740, 1140)),
                                AccessibilityElementSnapshot("3", "17 min", "", "TextView", "", false, true, true, BoundingRect(800, 1080, 960, 1140))
                            ),
                            ocrResult = OcrResult("Une pause pour protéger vos comptes Limite horaire atteinte: 50. 17 min", emptyList(), 0.96f, 25L)
                        )
                    )
                }
            }
        }
    }

    suspend fun exportDiagnosticsJson(): String {
        val history = historyFlow.value
        val logs = logsFlow.value
        val s = _settings.value
        val m = _machineState.value
        return repository.buildExportJson(
            settings = s,
            confirmedSession = m.progress.confirmedTasks,
            totalConfirmed = m.progress.totalConfirmedAllTime,
            history = history,
            logs = logs
        )
    }

    companion object {
        @Volatile
        private var instance: BotCoordinator? = null

        fun getInstance(context: Context): BotCoordinator {
            return instance ?: synchronized(this) {
                instance ?: BotCoordinator(context.applicationContext).also { instance = it }
            }
        }

        fun getOrNull(): BotCoordinator? = instance
    }
}
