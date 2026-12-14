package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.domain.model.CounterMode
import com.example.domain.model.OperatingMode
import com.example.domain.model.PerformanceMode
import com.example.engine.browser.BrowserManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.prBotDataStore: DataStore<Preferences> by preferencesDataStore(name = "prbot_settings")

data class BotSettings(
    val selectedBrowserPackage: String = BrowserManager.SYSTEM_DEFAULT_PACKAGE,
    val performanceMode: PerformanceMode = PerformanceMode.BALANCED,
    val ocrConfidenceThreshold: Float = 0.72f,
    val analysisIntervalMs: Long = 1300L,
    val taskCap: Int = 50,
    val pauseDurationMinutes: Int = 30,
    val counterMode: CounterMode = CounterMode.SESSION,
    val language: String = "fr",
    val detailedLogging: Boolean = true,
    val operatingMode: OperatingMode = OperatingMode.ASSISTED_CONFIRMATION,
    val targetSiteUrl: String = "https://pr.social/tasks",
    val persistedSessionCount: Int = 0,
    val sessionWasRunning: Boolean = false
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val BROWSER_PACKAGE = stringPreferencesKey("browser_package")
        val PERFORMANCE_MODE = stringPreferencesKey("performance_mode")
        val OCR_THRESHOLD = floatPreferencesKey("ocr_threshold")
        val ANALYSIS_INTERVAL_MS = intPreferencesKey("analysis_interval_ms")
        val TASK_CAP = intPreferencesKey("task_cap")
        val PAUSE_MINUTES = intPreferencesKey("pause_minutes")
        val COUNTER_MODE = stringPreferencesKey("counter_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val DETAILED_LOGGING = booleanPreferencesKey("detailed_logging")
        val OPERATING_MODE = stringPreferencesKey("operating_mode")
        val TARGET_SITE_URL = stringPreferencesKey("target_site_url")
        val PERSISTED_SESSION_COUNT = intPreferencesKey("persisted_session_count")
        val SESSION_WAS_RUNNING = booleanPreferencesKey("session_was_running")
    }

    val settingsFlow: Flow<BotSettings> = context.prBotDataStore.data.map { prefs ->
        BotSettings(
            selectedBrowserPackage = prefs[Keys.BROWSER_PACKAGE] ?: BrowserManager.SYSTEM_DEFAULT_PACKAGE,
            performanceMode = enumValueOrDefault(prefs[Keys.PERFORMANCE_MODE], PerformanceMode.BALANCED),
            ocrConfidenceThreshold = (prefs[Keys.OCR_THRESHOLD] ?: 0.72f).coerceIn(0.50f, 0.95f),
            analysisIntervalMs = (prefs[Keys.ANALYSIS_INTERVAL_MS] ?: 1300).toLong().coerceIn(500L, 5000L),
            taskCap = (prefs[Keys.TASK_CAP] ?: 50).coerceIn(1, 200),
            pauseDurationMinutes = (prefs[Keys.PAUSE_MINUTES] ?: 30).coerceIn(1, 120),
            counterMode = enumValueOrDefault(prefs[Keys.COUNTER_MODE], CounterMode.SESSION),
            language = prefs[Keys.LANGUAGE] ?: "fr",
            detailedLogging = prefs[Keys.DETAILED_LOGGING] ?: true,
            operatingMode = enumValueOrDefault(prefs[Keys.OPERATING_MODE], OperatingMode.ASSISTED_CONFIRMATION),
            targetSiteUrl = prefs[Keys.TARGET_SITE_URL] ?: "https://pr.social/tasks",
            persistedSessionCount = prefs[Keys.PERSISTED_SESSION_COUNT] ?: 0,
            sessionWasRunning = prefs[Keys.SESSION_WAS_RUNNING] ?: false
        )
    }

    suspend fun updateBrowserPackage(pkg: String) {
        context.prBotDataStore.edit { it[Keys.BROWSER_PACKAGE] = pkg }
    }

    suspend fun updatePerformanceMode(mode: PerformanceMode) {
        context.prBotDataStore.edit { it[Keys.PERFORMANCE_MODE] = mode.name }
    }

    suspend fun updateOcrThreshold(threshold: Float) {
        context.prBotDataStore.edit { it[Keys.OCR_THRESHOLD] = threshold.coerceIn(0.50f, 0.95f) }
    }

    suspend fun updateAnalysisIntervalMs(ms: Int) {
        context.prBotDataStore.edit { it[Keys.ANALYSIS_INTERVAL_MS] = ms.coerceIn(500, 5000) }
    }

    suspend fun updateTaskCap(cap: Int) {
        context.prBotDataStore.edit { it[Keys.TASK_CAP] = cap.coerceIn(1, 200) }
    }

    suspend fun updatePauseMinutes(minutes: Int) {
        context.prBotDataStore.edit { it[Keys.PAUSE_MINUTES] = minutes.coerceIn(1, 120) }
    }

    suspend fun updateCounterMode(mode: CounterMode) {
        context.prBotDataStore.edit { it[Keys.COUNTER_MODE] = mode.name }
    }

    suspend fun updateLanguage(lang: String) {
        context.prBotDataStore.edit { it[Keys.LANGUAGE] = lang }
    }

    suspend fun updateDetailedLogging(enabled: Boolean) {
        context.prBotDataStore.edit { it[Keys.DETAILED_LOGGING] = enabled }
    }

    suspend fun updateOperatingMode(mode: OperatingMode) {
        context.prBotDataStore.edit { it[Keys.OPERATING_MODE] = mode.name }
    }

    suspend fun updateTargetSiteUrl(url: String) {
        context.prBotDataStore.edit { it[Keys.TARGET_SITE_URL] = url.trim() }
    }

    suspend fun updateSessionRuntime(count: Int, wasRunning: Boolean) {
        context.prBotDataStore.edit {
            it[Keys.PERSISTED_SESSION_COUNT] = count.coerceAtLeast(0)
            it[Keys.SESSION_WAS_RUNNING] = wasRunning
        }
    }

    private inline fun <reified T : Enum<T>> enumValueOrDefault(raw: String?, default: T): T {
        if (raw.isNullOrBlank()) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }
}
