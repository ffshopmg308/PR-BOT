package com.example.data.repository

import com.example.data.local.BotLogDao
import com.example.data.local.BotLogEntity
import com.example.data.local.TaskHistoryDao
import com.example.data.local.TaskHistoryEntity
import com.example.data.local.VerificationDao
import com.example.data.local.VerificationRecordEntity
import com.example.data.preferences.BotSettings
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

object LogSanitizer {
    private val secretPatterns = listOf(
        Regex("(?i)(password|mot_de_passe|mdp|token|bearer|secret|api_key|cookie)\\s*[:=]\\s*\\S+"),
        Regex("(?i)authorization\\s*:\\s*\\S+")
    )

    fun sanitize(raw: String): String {
        var result = raw
        for (pattern in secretPatterns) {
            result = pattern.replace(result) { match ->
                val key = match.value.substringBefore(':').substringBefore('=')
                "$key=[MASQUÉ]"
            }
        }
        return result
    }
}

class PrBotRepository(
    private val historyDao: TaskHistoryDao,
    private val verificationDao: VerificationDao,
    private val logDao: BotLogDao
) {
    val historyFlow: Flow<List<TaskHistoryEntity>> = historyDao.observeHistory()
    val totalConfirmedFlow: Flow<Int> = historyDao.observeTotalConfirmedCount()
    val logsFlow: Flow<List<BotLogEntity>> = logDao.observeLogs()

    suspend fun recordTaskResult(
        taskTitle: String,
        targetHandle: String,
        resultStatus: String,
        durationMs: Long,
        failureReason: String? = null,
        confirmationProof: String? = null,
        domain: String = ""
    ) {
        historyDao.insert(
            TaskHistoryEntity(
                timestampMs = System.currentTimeMillis(),
                taskTitle = taskTitle,
                targetHandle = targetHandle,
                resultStatus = resultStatus,
                durationMs = durationMs.coerceAtLeast(0L),
                failureReason = failureReason?.let { LogSanitizer.sanitize(it) },
                confirmationProof = confirmationProof?.let { LogSanitizer.sanitize(it) },
                domain = domain
            )
        )
        if (resultStatus == "CONFIRMED" || resultStatus == "ALREADY_DONE") {
            verificationDao.upsert(
                VerificationRecordEntity(
                    normalizedHandle = targetHandle.lowercase().let { if (it.startsWith("@")) it else "@$it" },
                    lastVerifiedState = resultStatus,
                    confirmedAtMs = System.currentTimeMillis(),
                    source = domain.ifBlank { "local_check" }
                )
            )
        }
    }

    suspend fun getConfirmedHandles(): Set<String> = verificationDao.getConfirmedHandles().toSet()

    suspend fun addLog(level: String, category: String, message: String, confidence: Float? = null) {
        logDao.insert(
            BotLogEntity(
                timestampMs = System.currentTimeMillis(),
                level = level,
                category = category,
                message = LogSanitizer.sanitize(message),
                confidence = confidence
            )
        )
        logDao.pruneOld()
    }

    suspend fun clearLogs() = logDao.clearAll()

    suspend fun clearHistory() = historyDao.clearAll()

    fun buildExportJson(
        settings: BotSettings,
        confirmedSession: Int,
        totalConfirmed: Int,
        history: List<TaskHistoryEntity>,
        logs: List<BotLogEntity>
    ): String {
        val root = JSONObject().apply {
            put("app", "PR Bot")
            put("exportedAtMs", System.currentTimeMillis())
            put("session", JSONObject().apply {
                put("confirmedTasks", confirmedSession)
                put("taskCap", settings.taskCap)
                put("pauseMinutes", settings.pauseDurationMinutes)
                put("totalConfirmedAllTime", totalConfirmed)
                put("performanceMode", settings.performanceMode.name)
                put("operatingMode", settings.operatingMode.name)
                put("selectedBrowser", settings.selectedBrowserPackage)
            })
            put("history", JSONArray().apply {
                history.forEach { item ->
                    put(JSONObject().apply {
                        put("timestampMs", item.timestampMs)
                        put("taskTitle", item.taskTitle)
                        put("targetHandle", item.targetHandle)
                        put("resultStatus", item.resultStatus)
                        put("durationMs", item.durationMs)
                        put("failureReason", item.failureReason ?: JSONObject.NULL)
                        put("confirmationProof", item.confirmationProof ?: JSONObject.NULL)
                        put("domain", item.domain)
                    })
                }
            })
            put("logs", JSONArray().apply {
                logs.forEach { log ->
                    put(JSONObject().apply {
                        put("timestampMs", log.timestampMs)
                        put("level", log.level)
                        put("category", log.category)
                        put("message", LogSanitizer.sanitize(log.message))
                        put("confidence", log.confidence ?: JSONObject.NULL)
                    })
                }
            })
        }
        return root.toString(2)
    }
}
