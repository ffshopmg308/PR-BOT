package com.example.domain.model

enum class BotState(val labelFr: String, val isTerminalOrSafeStop: Boolean = false) {
    IDLE("En attente"),
    APP_OPENING("Ouverture de l'application"),
    BROWSER_OPENING("Ouverture du navigateur"),
    PAGE_LOADING("Chargement de la page"),
    LOGIN_REQUIRED("Connexion requise", true),
    TASK_LIST("Liste des tâches"),
    TASK_DETAILS("Détail de la tâche"),
    TASK_AVAILABLE("Tâche disponible"),
    TASK_RESERVED("Tâche réservée"),
    TASK_IN_PROGRESS("Tâche en cours"),
    ACTION_REQUIRES_CONFIRMATION("Validation humaine requise", true),
    ACTION_EXECUTED("Action envoyée"),
    ACTION_VERIFYING("Vérification du résultat"),
    ACTION_CONFIRMED("Résultat confirmé"),
    TASK_COMPLETED("Tâche terminée"),
    TASK_ALREADY_DONE("Tâche déjà effectuée"),
    TASK_EXPIRED("Tâche expirée"),
    TASK_UNAVAILABLE("Tâche indisponible"),
    NAVIGATION_ERROR("Erreur de navigation", true),
    NETWORK_ERROR("Erreur réseau"),
    CAPTCHA_OR_SECURITY_CHECK("Contrôle de sécurité", true),
    SESSION_EXPIRED("Session expirée", true),
    PAUSED("En pause"),
    STOPPED("Arrêté", true),
    RECOVERY("Récupération")
}

enum class BotCommand {
    START,
    PAUSE,
    RESUME,
    STOP,
    RESTART_SESSION,
    OPEN_SETTINGS,
    SELECT_BROWSER,
    CHECK_STATUS,
    EXPORT_LOGS,
    CLEAR_SESSION_DATA
}

enum class PerformanceMode(val labelFr: String) {
    ECONOMY("Économie"),
    BALANCED("Équilibré"),
    PERFORMANCE("Performance")
}

enum class CounterMode(val labelFr: String) {
    SESSION("Session (remise à zéro après arrêt)"),
    PERSISTENT("Persistant (conservé entre redémarrages)")
}

enum class OperatingMode(val labelFr: String) {
    ASSISTED_CONFIRMATION("Assisté — confirmation humaine requise (recommandé)"),
    AUTHORIZED_AUTO("Automatique — réservé aux sites autorisés / démo locale")
}

data class TransitionSpec(
    val from: BotState,
    val to: BotState,
    val entryCondition: String,
    val allowedAction: String,
    val timeoutMs: Long = 15_000L,
    val maxRetries: Int = 2,
    val successProof: String,
    val recoveryStrategy: String,
    val safeExit: BotState = BotState.STOPPED
)

data class TaskItem(
    val id: String,
    val platform: String,
    val taskType: String,
    val targetHandle: String,
    val rewardText: String,
    val remainingSpots: Int,
    val profileUrl: String = ""
)

data class SessionProgress(
    val confirmedTasks: Int = 0,
    val taskCap: Int = 50,
    val pauseDurationMinutes: Int = 30,
    val pauseRemainingSeconds: Long = 0L,
    val totalConfirmedAllTime: Int = 0,
    val sessionActive: Boolean = false,
    val interruptedPreviousCount: Int = 0
)
