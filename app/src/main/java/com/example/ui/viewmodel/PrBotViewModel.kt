package com.example.ui.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.BotLogEntity
import com.example.data.local.TaskHistoryEntity
import com.example.data.preferences.BotSettings
import com.example.domain.model.BotCommand
import com.example.domain.model.CounterMode
import com.example.domain.model.OperatingMode
import com.example.domain.model.PerformanceMode
import com.example.domain.model.RecognitionMatch
import com.example.engine.browser.InstalledBrowser
import com.example.engine.performance.DeviceTelemetry
import com.example.engine.statemachine.StateMachineSnapshot
import com.example.service.BotCoordinator
import com.example.service.LiveActivityInsight
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PrBotViewModel(application: Application) : AndroidViewModel(application) {

    private val coordinator = BotCoordinator.getInstance(application)

    val settings: StateFlow<BotSettings> = coordinator.settings
    val machineState: StateFlow<StateMachineSnapshot> = coordinator.machineState
    val activityInsight: StateFlow<LiveActivityInsight> = coordinator.activityInsight
    val accessibilityEnabled: StateFlow<Boolean> = coordinator.accessibilityEnabled
    val installedBrowsers: StateFlow<List<InstalledBrowser>> = coordinator.installedBrowsers
    val telemetry: StateFlow<DeviceTelemetry> = coordinator.telemetry
    val demoServerUrl: StateFlow<String?> = coordinator.demoServerUrl
    val pendingHumanConfirmation: StateFlow<RecognitionMatch?> = coordinator.pendingHumanConfirmation
    val history: StateFlow<List<TaskHistoryEntity>> = coordinator.historyFlow
    val logs: StateFlow<List<BotLogEntity>> = coordinator.logsFlow

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun sendCommand(command: BotCommand) {
        coordinator.dispatchCommand(command)
    }

    fun refreshDiagnostics() {
        coordinator.refreshDiagnostics()
    }

    fun resolveRecovery(resumePrevious: Boolean) {
        coordinator.resolveRecoveryPrompt(resumePrevious)
    }

    fun confirmHumanAction(approved: Boolean) {
        coordinator.confirmHumanAction(approved)
    }

    fun openTargetSite() {
        val url = settings.value.targetSiteUrl.ifBlank { "https://pr.social/tasks" }
        coordinator.openTargetInBrowser(url)
        _statusBanner.value = "Ouverture directe du site : $url"
    }

    fun launchLocalDemo() {
        val url = coordinator.startLocalDemoAndOpen()
        _statusBanner.value = "Site de test lancé : $url"
    }

    fun runScenario(scenarioId: String) {
        coordinator.runScreenshotScenario(scenarioId)
    }

    fun openAccessibilitySettings() {
        val ctx = getApplication<Application>()
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(intent)
    }

    fun exportHistoryAndLogsToClipboard() {
        viewModelScope.launch {
            val json = coordinator.exportDiagnosticsJson()
            val ctx = getApplication<Application>()
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("PR Bot Export JSON", json))
            _statusBanner.value = "Export JSON copié (${json.length} caractères) — importable dans la version Web."
        }
    }

    fun shareExportJson() {
        viewModelScope.launch {
            val json = coordinator.exportDiagnosticsJson()
            val ctx = getApplication<Application>()
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_SUBJECT, "PR Bot — Export historique & logs")
                putExtra(Intent.EXTRA_TEXT, json)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(sendIntent, "Exporter les logs PR Bot").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(chooser)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            coordinator.repository.clearHistory()
            _statusBanner.value = "Historique local effacé."
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            coordinator.repository.clearLogs()
            _statusBanner.value = "Journaux effacés."
        }
    }

    // Settings updates
    fun setBrowserPackage(pkg: String) = viewModelScope.launch {
        coordinator.settingsRepository.updateBrowserPackage(pkg)
    }

    fun setPerformanceMode(mode: PerformanceMode) = viewModelScope.launch {
        coordinator.settingsRepository.updatePerformanceMode(mode)
    }

    fun setOcrThreshold(value: Float) = viewModelScope.launch {
        coordinator.settingsRepository.updateOcrThreshold(value)
    }

    fun setAnalysisIntervalMs(ms: Int) = viewModelScope.launch {
        coordinator.settingsRepository.updateAnalysisIntervalMs(ms)
    }

    fun setTaskCap(cap: Int) = viewModelScope.launch {
        coordinator.settingsRepository.updateTaskCap(cap)
    }

    fun setPauseMinutes(minutes: Int) = viewModelScope.launch {
        coordinator.settingsRepository.updatePauseMinutes(minutes)
    }

    fun setCounterMode(mode: CounterMode) = viewModelScope.launch {
        coordinator.settingsRepository.updateCounterMode(mode)
    }

    fun setLanguage(lang: String) = viewModelScope.launch {
        coordinator.settingsRepository.updateLanguage(lang)
    }

    fun setDetailedLogging(enabled: Boolean) = viewModelScope.launch {
        coordinator.settingsRepository.updateDetailedLogging(enabled)
    }

    fun setOperatingMode(mode: OperatingMode) = viewModelScope.launch {
        coordinator.settingsRepository.updateOperatingMode(mode)
    }

    fun setTargetSiteUrl(url: String) = viewModelScope.launch {
        coordinator.settingsRepository.updateTargetSiteUrl(url)
    }
}
