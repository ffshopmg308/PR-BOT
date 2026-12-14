package com.example.engine.performance

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.example.domain.model.PerformanceMode

data class AdaptiveSchedule(
    val analysisIntervalMs: Long,
    val ocrIntervalMs: Long,
    val imageScaleFactor: Float,
    val maxParallelTasks: Int,
    val retryDelayMs: Long
)

data class DeviceTelemetry(
    val availableRamMb: Long,
    val totalRamMb: Long,
    val lowMemoryWarning: Boolean,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val batteryTempCelsius: Float?,
    val thermalStatusLabel: String,
    val networkQualityLabel: String,
    val isNetworkConnected: Boolean,
    val cpuCoreCount: Int,
    val averageOcrMs: Long,
    val uiResponseMs: Long,
    val estimatedCycleNote: String,
    val schedule: AdaptiveSchedule,
    val metricSources: String
)

class DeviceTelemetryMonitor(private val context: Context) {

    private val ocrDurations = ArrayDeque<Long>()

    fun recordOcrDuration(ms: Long) {
        if (ocrDurations.size >= 15) ocrDurations.removeFirst()
        ocrDurations.addLast(ms.coerceAtLeast(1L))
    }

    fun averageOcrMs(): Long {
        return if (ocrDurations.isEmpty()) 0L else ocrDurations.average().toLong()
    }

    fun snapshot(mode: PerformanceMode, uiResponseMs: Long = 16L): DeviceTelemetry {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val availMb = memInfo.availMem / (1024L * 1024L)
        val totalMb = memInfo.totalMem / (1024L * 1024L)

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val rawTemp = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val tempC = if (rawTemp != Int.MIN_VALUE) rawTemp / 10f else null

        val (thermalCode, thermalLabel) = readThermalStatus()
        val (connected, netLabel) = readNetworkQuality()
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val avgOcr = averageOcrMs()

        val schedule = computeAdaptiveSchedule(
            mode = mode,
            lowMemory = memInfo.lowMemory || availMb < 350L,
            batteryPct = batteryPct,
            isCharging = isCharging,
            thermalCode = thermalCode,
            avgOcrMs = avgOcr
        )

        val cycleNote = buildString {
            append("Analyse chaque ${schedule.analysisIntervalMs}ms, OCR chaque ${schedule.ocrIntervalMs}ms, ")
            append("échelle ${(schedule.imageScaleFactor * 100).toInt()}%")
            if (thermalCode >= 3) append(" (réduit pour température)")
            if (memInfo.lowMemory) append(" (réduit pour RAM faible)")
        }

        val sources = buildString {
            append("ActivityManager.MemoryInfo, Intent.ACTION_BATTERY_CHANGED, ")
            append(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "PowerManager.getCurrentThermalStatus(API 29+)" else "Température batterie (fallback API <29)")
            append(", ConnectivityManager.NetworkCapabilities")
        }

        return DeviceTelemetry(
            availableRamMb = availMb,
            totalRamMb = totalMb,
            lowMemoryWarning = memInfo.lowMemory,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            batteryTempCelsius = tempC,
            thermalStatusLabel = thermalLabel,
            networkQualityLabel = netLabel,
            isNetworkConnected = connected,
            cpuCoreCount = cores,
            averageOcrMs = avgOcr,
            uiResponseMs = uiResponseMs,
            estimatedCycleNote = cycleNote,
            schedule = schedule,
            metricSources = sources
        )
    }

    fun computeAdaptiveSchedule(
        mode: PerformanceMode,
        lowMemory: Boolean,
        batteryPct: Int,
        isCharging: Boolean,
        thermalCode: Int,
        avgOcrMs: Long
    ): AdaptiveSchedule {
        var base = when (mode) {
            PerformanceMode.ECONOMY -> AdaptiveSchedule(
                analysisIntervalMs = 2400L,
                ocrIntervalMs = 4200L,
                imageScaleFactor = 0.55f,
                maxParallelTasks = 1,
                retryDelayMs = 3000L
            )
            PerformanceMode.BALANCED -> AdaptiveSchedule(
                analysisIntervalMs = 1300L,
                ocrIntervalMs = 2200L,
                imageScaleFactor = 0.75f,
                maxParallelTasks = 1,
                retryDelayMs = 2000L
            )
            PerformanceMode.PERFORMANCE -> AdaptiveSchedule(
                analysisIntervalMs = 750L,
                ocrIntervalMs = 1300L,
                imageScaleFactor = 0.90f,
                maxParallelTasks = 2,
                retryDelayMs = 1200L
            )
        }

        // Throttle dynamically on modest / heated / low-battery devices
        if (lowMemory || (batteryPct in 1..18 && !isCharging) || thermalCode >= 3) {
            base = base.copy(
                analysisIntervalMs = (base.analysisIntervalMs * 1.6f).toLong(),
                ocrIntervalMs = (base.ocrIntervalMs * 1.6f).toLong(),
                imageScaleFactor = (base.imageScaleFactor - 0.15f).coerceAtLeast(0.50f),
                maxParallelTasks = 1,
                retryDelayMs = (base.retryDelayMs * 1.5f).toLong()
            )
        } else if (avgOcrMs > 900L) {
            base = base.copy(
                ocrIntervalMs = (base.ocrIntervalMs + avgOcrMs).coerceAtMost(5000L),
                imageScaleFactor = (base.imageScaleFactor - 0.10f).coerceAtLeast(0.50f)
            )
        }
        return base
    }

    private fun readThermalStatus(): Pair<Int, String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val code = pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
            val label = when (code) {
                PowerManager.THERMAL_STATUS_NONE -> "Normal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Tiède (léger)"
                PowerManager.THERMAL_STATUS_MODERATE -> "Modéré"
                PowerManager.THERMAL_STATUS_SEVERE -> "Élevé (ralentissement)"
                PowerManager.THERMAL_STATUS_CRITICAL -> "Critique"
                else -> "Indéterminé"
            }
            return code to label
        }
        return 0 to "API thermique >= Android 10 (température batterie utilisée)"
    }

    private fun readNetworkQuality(): Pair<Boolean, String> {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false to "Inconnu"
        val network = cm.activeNetwork ?: return false to "Hors ligne"
        val caps = cm.getNetworkCapabilities(network) ?: return false to "Hors ligne"
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellulaire (LTE/5G)"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Réseau actif"
        }
        return true to if (validated) "$transport · Connecté" else "$transport · Limité"
    }
}
