package com.example.engine.statemachine

import com.example.domain.model.BotCommand
import com.example.domain.model.BotState
import com.example.domain.model.CounterMode
import com.example.domain.model.SessionProgress
import com.example.domain.model.TaskItem
import com.example.domain.model.TransitionSpec

data class StateMachineSnapshot(
    val state: BotState = BotState.IDLE,
    val currentTask: TaskItem? = null,
    val progress: SessionProgress = SessionProgress(),
    val counterMode: CounterMode = CounterMode.SESSION,
    val retryCount: Int = 0,
    val maxRetries: Int = 2,
    val stateEnteredAtMs: Long = 0L,
    val pauseEndsAtMs: Long? = null,
    val lastReason: String = "Prêt au démarrage",
    val lastConfirmedAction: String = "Aucune action confirmée",
    val lastError: String? = null,
    val pendingRecoveryPrompt: Boolean = false
)

class BotStateMachine(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private var snapshot = StateMachineSnapshot(stateEnteredAtMs = clockMs())
    private val confirmedTaskIds = mutableSetOf<String>()

    val transitionTable: List<TransitionSpec> = listOf(
        TransitionSpec(
            from = BotState.IDLE,
            to = BotState.BROWSER_OPENING,
            entryCondition = "Commande START validée et session active",
            allowedAction = "Ouvrir le navigateur choisi sur le domaine autorisé",
            timeoutMs = 10_000L,
            maxRetries = 1,
            successProof = "Fenêtre navigateur détectée au premier plan",
            recoveryStrategy = "Proposer un navigateur alternatif ou arrêter",
            safeExit = BotState.NAVIGATION_ERROR
        ),
        TransitionSpec(
            from = BotState.BROWSER_OPENING,
            to = BotState.PAGE_LOADING,
            entryCondition = "Navigateur ouvert sur l'URL cible",
            allowedAction = "Attendre le rendu initial de la page",
            timeoutMs = 15_000L,
            maxRetries = 1,
            successProof = "Liste des tâches ou modale détectée",
            recoveryStrategy = "Recharger une seule fois si page blanche sûre",
            safeExit = BotState.NAVIGATION_ERROR
        ),
        TransitionSpec(
            from = BotState.PAGE_LOADING,
            to = BotState.TASK_LIST,
            entryCondition = "Textes de liste des tâches reconnus",
            allowedAction = "Sélectionner une tâche non effectuée",
            timeoutMs = 10_000L,
            maxRetries = 2,
            successProof = "Ouverture de la modale détail tâche",
            recoveryStrategy = "Attendre stabilisation puis réanalyser",
            safeExit = BotState.STOPPED
        ),
        TransitionSpec(
            from = BotState.TASK_AVAILABLE,
            to = BotState.TASK_RESERVED,
            entryCondition = "Bouton Commencer actif & confiance >= seuil",
            allowedAction = "Démarrer la tâche (sur domaine autorisé ou après validation humaine)",
            timeoutMs = 8_000L,
            maxRetries = 1,
            successProof = "Badge En cours ou toast Tâche commencée ou lien visible",
            recoveryStrategy = "Si 'Toutes les places sont prises', passer à TASK_UNAVAILABLE",
            safeExit = BotState.ACTION_REQUIRES_CONFIRMATION
        ),
        TransitionSpec(
            from = BotState.TASK_IN_PROGRESS,
            to = BotState.ACTION_VERIFYING,
            entryCondition = "Profil cible vérifié ou déjà abonné",
            allowedAction = "Cliquer sur Vérifier mon abonnement après retour sur la page tâche",
            timeoutMs = 15_000L,
            maxRetries = 2,
            successProof = "Bouton Vérification... puis retour liste ou incrément solde/tâche",
            recoveryStrategy = "Ne jamais compter sans changement d'état visible confirmé",
            safeExit = BotState.ACTION_REQUIRES_CONFIRMATION
        ),
        TransitionSpec(
            from = BotState.ACTION_VERIFYING,
            to = BotState.TASK_COMPLETED,
            entryCondition = "Changement d'état visible confirmé par le site",
            allowedAction = "Incrémenter compteur 0/50 et enregistrer historique",
            timeoutMs = 5_000L,
            maxRetries = 0,
            successProof = "Modale fermée ou statut Confirmé visible",
            recoveryStrategy = "Si état inchangé, marquer échec sans incrémenter",
            safeExit = BotState.TASK_LIST
        ),
        TransitionSpec(
            from = BotState.TASK_COMPLETED,
            to = BotState.PAUSED,
            entryCondition = "confirmedTasks >= taskCap (défaut 50)",
            allowedAction = "Activer pause obligatoire de 30 minutes",
            timeoutMs = 1_800_000L,
            maxRetries = 0,
            successProof = "Minuteur de pause actif jusqu'à échéance",
            recoveryStrategy = "Maintenir pause même en cas de redémarrage",
            safeExit = BotState.STOPPED
        )
    )

    fun current(): StateMachineSnapshot = refreshPauseCountdown(snapshot)

    fun configure(
        taskCap: Int,
        pauseDurationMinutes: Int,
        counterMode: CounterMode,
        totalConfirmedAllTime: Int,
        persistedSessionCount: Int = 0,
        wasInterrupted: Boolean = false
    ) {
        val restoredCount = if (counterMode == CounterMode.PERSISTENT) persistedSessionCount else 0
        snapshot = snapshot.copy(
            counterMode = counterMode,
            progress = snapshot.progress.copy(
                confirmedTasks = restoredCount,
                taskCap = taskCap.coerceAtLeast(1),
                pauseDurationMinutes = pauseDurationMinutes.coerceAtLeast(1),
                totalConfirmedAllTime = totalConfirmedAllTime,
                interruptedPreviousCount = if (wasInterrupted) persistedSessionCount else 0
            ),
            pendingRecoveryPrompt = wasInterrupted && persistedSessionCount > 0 && counterMode == CounterMode.SESSION
        )
    }

    fun applyInterruptedRecoveryChoice(resumePreviousCount: Boolean): StateMachineSnapshot {
        val prev = snapshot.progress.interruptedPreviousCount
        snapshot = snapshot.copy(
            state = if (resumePreviousCount) BotState.RECOVERY else BotState.IDLE,
            pendingRecoveryPrompt = false,
            progress = snapshot.progress.copy(
                confirmedTasks = if (resumePreviousCount) prev else 0,
                interruptedPreviousCount = 0
            ),
            lastReason = if (resumePreviousCount) {
                "Session précédente reprise ($prev/${snapshot.progress.taskCap})"
            } else {
                "Nouvelle session initialisée à 0/${snapshot.progress.taskCap}"
            }
        )
        return current()
    }

    fun executeCommand(command: BotCommand): StateMachineSnapshot {
        val now = clockMs()
        snapshot = when (command) {
            BotCommand.START -> {
                if (snapshot.state == BotState.PAUSED && !isPauseFinished(now)) {
                    snapshot.copy(
                        lastReason = "Pause en cours — reprise impossible avant la fin du minuteur."
                    )
                } else {
                    snapshot.copy(
                        state = BotState.BROWSER_OPENING,
                        stateEnteredAtMs = now,
                        retryCount = 0,
                        lastError = null,
                        progress = snapshot.progress.copy(sessionActive = true),
                        lastReason = "Démarrage validé par l'utilisateur"
                    )
                }
            }

            BotCommand.PAUSE -> {
                snapshot.copy(
                    state = BotState.PAUSED,
                    stateEnteredAtMs = now,
                    pauseEndsAtMs = now + snapshot.progress.pauseDurationMinutes * 60_000L,
                    lastReason = "Mise en pause manuelle"
                )
            }

            BotCommand.RESUME -> {
                if (snapshot.state == BotState.PAUSED && !isPauseFinished(now)) {
                    snapshot.copy(
                        lastReason = "Pause de sécurité encore active (${remainingPauseSeconds(now)}s restantes)."
                    )
                } else {
                    snapshot.copy(
                        state = BotState.TASK_LIST,
                        stateEnteredAtMs = now,
                        pauseEndsAtMs = null,
                        progress = snapshot.progress.copy(sessionActive = true, pauseRemainingSeconds = 0L),
                        lastReason = "Reprise de la session"
                    )
                }
            }

            BotCommand.STOP -> {
                val resetCount = if (snapshot.counterMode == CounterMode.SESSION) 0 else snapshot.progress.confirmedTasks
                snapshot.copy(
                    state = BotState.STOPPED,
                    stateEnteredAtMs = now,
                    currentTask = null,
                    retryCount = 0,
                    pauseEndsAtMs = null,
                    progress = snapshot.progress.copy(
                        confirmedTasks = resetCount,
                        pauseRemainingSeconds = 0L,
                        sessionActive = false
                    ),
                    lastReason = if (snapshot.counterMode == CounterMode.SESSION) {
                        "Arrêt complet — compteur de session remis à 0/${snapshot.progress.taskCap}"
                    } else {
                        "Arrêt complet — compteur persistant conservé (${resetCount}/${snapshot.progress.taskCap})"
                    }
                )
            }

            BotCommand.RESTART_SESSION, BotCommand.CLEAR_SESSION_DATA -> {
                confirmedTaskIds.clear()
                snapshot.copy(
                    state = BotState.IDLE,
                    stateEnteredAtMs = now,
                    currentTask = null,
                    retryCount = 0,
                    pauseEndsAtMs = null,
                    lastError = null,
                    progress = snapshot.progress.copy(
                        confirmedTasks = 0,
                        pauseRemainingSeconds = 0L,
                        sessionActive = false
                    ),
                    lastReason = "Compteur de session réinitialisé à 0/${snapshot.progress.taskCap}"
                )
            }

            BotCommand.CHECK_STATUS,
            BotCommand.OPEN_SETTINGS,
            BotCommand.SELECT_BROWSER,
            BotCommand.EXPORT_LOGS -> snapshot
        }
        return current()
    }

    fun selectTask(task: TaskItem): StateMachineSnapshot {
        val now = clockMs()
        if (confirmedTaskIds.contains(task.id)) {
            snapshot = snapshot.copy(
                state = BotState.TASK_ALREADY_DONE,
                currentTask = task,
                stateEnteredAtMs = now,
                lastReason = "Doublon détecté localement pour ${task.targetHandle} — tâche ignorée"
            )
            return current()
        }
        snapshot = snapshot.copy(
            state = BotState.TASK_DETAILS,
            currentTask = task,
            stateEnteredAtMs = now,
            retryCount = 0,
            lastReason = "Ouverture de la tâche ${task.targetHandle} (${task.rewardText})"
        )
        return current()
    }

    fun trackActiveTaskHandle(handle: String, domain: String) {
        val clean = handle.trim().lowercase()
        if (clean.isEmpty()) return
        val normalized = if (clean.startsWith("@")) clean else "@$clean"
        if (snapshot.currentTask?.targetHandle?.equals(normalized, ignoreCase = true) == true) return
        snapshot = snapshot.copy(
            currentTask = TaskItem(
                id = "live_${normalized.removePrefix("@")}",
                platform = "Instagram",
                taskType = "Abonnement sur Instagram",
                targetHandle = normalized,
                rewardText = "$0.002",
                remainingSpots = 1,
                profileUrl = domain
            )
        )
    }

    fun onRecognitionState(
        detectedState: BotState,
        reason: String,
        requiresHumanConfirmation: Boolean,
        pauseDurationOverrideMinutes: Int? = null
    ): StateMachineSnapshot {
        val now = clockMs()
        // Never leave pause prematurely while cooldown is active
        if (snapshot.state == BotState.PAUSED && !isPauseFinished(now)) {
            return current()
        }

        // Once stopped or halted on a security/login error, ignore background screen updates until user restarts
        if (!snapshot.progress.sessionActive && snapshot.state in setOf(
                BotState.STOPPED,
                BotState.CAPTCHA_OR_SECURITY_CHECK,
                BotState.LOGIN_REQUIRED,
                BotState.SESSION_EXPIRED,
                BotState.NAVIGATION_ERROR
            )
        ) {
            return current()
        }

        if (detectedState == BotState.PAUSED) {
            val mins = pauseDurationOverrideMinutes ?: snapshot.progress.pauseDurationMinutes
            snapshot = snapshot.copy(
                state = BotState.PAUSED,
                stateEnteredAtMs = now,
                pauseEndsAtMs = now + mins * 60_000L,
                lastReason = reason
            )
            return current()
        }

        if (detectedState in setOf(
                BotState.CAPTCHA_OR_SECURITY_CHECK,
                BotState.LOGIN_REQUIRED,
                BotState.SESSION_EXPIRED,
                BotState.NAVIGATION_ERROR
            )
        ) {
            snapshot = snapshot.copy(
                state = detectedState,
                stateEnteredAtMs = now,
                lastError = reason,
                lastReason = reason,
                progress = snapshot.progress.copy(sessionActive = false)
            )
            return current()
        }

        val targetState = if (requiresHumanConfirmation &&
            detectedState in setOf(BotState.TASK_AVAILABLE, BotState.ACTION_REQUIRES_CONFIRMATION)
        ) {
            BotState.ACTION_REQUIRES_CONFIRMATION
        } else {
            detectedState
        }

        val nextRetries = if (targetState in setOf(
                BotState.TASK_LIST,
                BotState.TASK_AVAILABLE,
                BotState.TASK_IN_PROGRESS,
                BotState.TASK_COMPLETED,
                BotState.ACTION_CONFIRMED
            )
        ) {
            0
        } else {
            snapshot.retryCount
        }

        snapshot = snapshot.copy(
            state = targetState,
            stateEnteredAtMs = now,
            retryCount = nextRetries,
            lastReason = reason
        )
        return current()
    }

    fun markActionSent(actionDescription: String): StateMachineSnapshot {
        val now = clockMs()
        // Sending a click NEVER increments the confirmed counter
        snapshot = snapshot.copy(
            state = BotState.ACTION_EXECUTED,
            stateEnteredAtMs = now,
            lastReason = "Action envoyée ($actionDescription) — en attente de vérification visuelle"
        )
        return current()
    }

    fun beginVerification(): StateMachineSnapshot {
        val now = clockMs()
        snapshot = snapshot.copy(
            state = BotState.ACTION_VERIFYING,
            stateEnteredAtMs = now,
            lastReason = "Vérification de la transition sur le site..."
        )
        return current()
    }

    fun confirmTaskCompleted(proof: String): StateMachineSnapshot {
        val now = clockMs()
        val task = snapshot.currentTask
        if (task != null) {
            confirmedTaskIds.add(task.id)
        }
        val nextCount = snapshot.progress.confirmedTasks + 1
        val nextTotal = snapshot.progress.totalConfirmedAllTime + 1
        val capReached = nextCount >= snapshot.progress.taskCap

        snapshot = if (capReached) {
            val pauseEnd = now + snapshot.progress.pauseDurationMinutes * 60_000L
            snapshot.copy(
                state = BotState.PAUSED,
                stateEnteredAtMs = now,
                pauseEndsAtMs = pauseEnd,
                currentTask = null,
                progress = snapshot.progress.copy(
                    confirmedTasks = nextCount,
                    totalConfirmedAllTime = nextTotal,
                    pauseRemainingSeconds = snapshot.progress.pauseDurationMinutes * 60L
                ),
                lastConfirmedAction = "${task?.targetHandle ?: "Tâche"} confirmée ($proof)",
                lastReason = "Plafond ${snapshot.progress.taskCap}/${snapshot.progress.taskCap} atteint — pause de ${snapshot.progress.pauseDurationMinutes} min activée"
            )
        } else {
            snapshot.copy(
                state = BotState.TASK_COMPLETED,
                stateEnteredAtMs = now,
                currentTask = null,
                retryCount = 0,
                progress = snapshot.progress.copy(
                    confirmedTasks = nextCount,
                    totalConfirmedAllTime = nextTotal
                ),
                lastConfirmedAction = "${task?.targetHandle ?: "Tâche"} confirmée ($proof)",
                lastReason = "Tâche confirmée ($nextCount/${snapshot.progress.taskCap}) : $proof"
            )
        }
        return current()
    }

    fun failVerificationWithoutCounting(reason: String): StateMachineSnapshot {
        val now = clockMs()
        val nextRetry = snapshot.retryCount + 1
        snapshot = if (nextRetry > snapshot.maxRetries) {
            snapshot.copy(
                state = BotState.ACTION_REQUIRES_CONFIRMATION,
                stateEnteredAtMs = now,
                retryCount = nextRetry,
                lastError = reason,
                lastReason = "Échec vérification après $nextRetry tentatives — compteur inchangé. Validation requise."
            )
        } else {
            snapshot.copy(
                state = BotState.RECOVERY,
                stateEnteredAtMs = now,
                retryCount = nextRetry,
                lastError = reason,
                lastReason = "Reprise ($nextRetry/${snapshot.maxRetries}) : $reason"
            )
        }
        return current()
    }

    fun checkTimeout(customTimeoutMs: Long? = null): StateMachineSnapshot {
        val now = clockMs()
        val elapsed = now - snapshot.stateEnteredAtMs
        val spec = transitionTable.firstOrNull { it.from == snapshot.state }
        val limit = customTimeoutMs ?: spec?.timeoutMs ?: 15_000L

        if (snapshot.state == BotState.PAUSED) {
            if (isPauseFinished(now)) {
                snapshot = snapshot.copy(
                    state = BotState.IDLE,
                    pauseEndsAtMs = null,
                    progress = snapshot.progress.copy(
                        confirmedTasks = 0,
                        pauseRemainingSeconds = 0L
                    ),
                    stateEnteredAtMs = now,
                    lastReason = "Fin de pause — prêt pour un nouveau cycle"
                )
            }
            return current()
        }

        val activeWaitStates = setOf(
            BotState.BROWSER_OPENING,
            BotState.PAGE_LOADING,
            BotState.ACTION_EXECUTED,
            BotState.ACTION_VERIFYING
        )
        if (snapshot.state in activeWaitStates && elapsed >= limit) {
            val nextRetry = snapshot.retryCount + 1
            snapshot = if (nextRetry <= (spec?.maxRetries ?: 1)) {
                snapshot.copy(
                    state = BotState.RECOVERY,
                    stateEnteredAtMs = now,
                    retryCount = nextRetry,
                    lastError = "Délai dépassé (${limit}ms) dans l'état ${snapshot.state.labelFr}",
                    lastReason = "Timeout (${limit}ms) — tentative de récupération $nextRetry"
                )
            } else {
                snapshot.copy(
                    state = spec?.safeExit ?: BotState.STOPPED,
                    stateEnteredAtMs = now,
                    lastError = "Timeout définitif dans ${snapshot.state.labelFr}",
                    lastReason = "Arrêt sûr après dépassement du délai maximal (${limit}ms)",
                    progress = snapshot.progress.copy(sessionActive = false)
                )
            }
        }
        return current()
    }

    fun safeStop(reason: String, targetState: BotState = BotState.STOPPED): StateMachineSnapshot {
        val now = clockMs()
        snapshot = snapshot.copy(
            state = targetState,
            stateEnteredAtMs = now,
            lastError = reason,
            lastReason = reason,
            progress = snapshot.progress.copy(sessionActive = false)
        )
        return current()
    }

    private fun refreshPauseCountdown(current: StateMachineSnapshot): StateMachineSnapshot {
        val end = current.pauseEndsAtMs ?: return current
        val rem = remainingPauseSeconds(clockMs())
        return if (rem <= 0L && current.state == BotState.PAUSED) {
            current.copy(
                state = BotState.IDLE,
                pauseEndsAtMs = null,
                progress = current.progress.copy(confirmedTasks = 0, pauseRemainingSeconds = 0L),
                lastReason = "Minuteur de pause terminé"
            )
        } else {
            current.copy(progress = current.progress.copy(pauseRemainingSeconds = rem))
        }
    }

    private fun isPauseFinished(nowMs: Long): Boolean {
        val end = snapshot.pauseEndsAtMs ?: return true
        return nowMs >= end
    }

    private fun remainingPauseSeconds(nowMs: Long): Long {
        val end = snapshot.pauseEndsAtMs ?: return 0L
        return ((end - nowMs) / 1000L).coerceAtLeast(0L)
    }
}
