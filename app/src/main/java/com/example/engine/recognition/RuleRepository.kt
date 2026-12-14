package com.example.engine.recognition

import android.content.Context
import com.example.domain.model.RecognitionRule
import com.example.domain.model.RecognitionRulesConfig
import org.json.JSONArray
import org.json.JSONObject

object RuleRepository {

    fun loadFromAssets(context: Context, assetName: String = "recognition_rules.json"): RecognitionRulesConfig {
        return try {
            val json = context.assets.open(assetName).bufferedReader().use { it.readText() }
            parseJson(json)
        } catch (_: Exception) {
            defaultConfig()
        }
    }

    fun parseJson(jsonString: String): RecognitionRulesConfig {
        val root = JSONObject(jsonString)
        val version = root.optString("version", "1.0.0")
        val defaultThreshold = root.optDouble("confidenceThresholdDefault", 0.72).toFloat()
        val excludedContainers = root.optJSONArray("excludedContainers").toStringList()
        val rulesArray = root.optJSONArray("rules") ?: JSONArray()
        val rules = buildList {
            for (i in 0 until rulesArray.length()) {
                val obj = rulesArray.getJSONObject(i)
                add(
                    RecognitionRule(
                        stateName = obj.getString("stateName"),
                        description = obj.optString("description", ""),
                        textExpressions = obj.optJSONArray("textExpressions").toStringList(),
                        excludedTextExpressions = obj.optJSONArray("excludedTextExpressions").toStringList(),
                        languages = obj.optJSONArray("languages").toStringList(),
                        indicativeColors = obj.optJSONArray("indicativeColors").toStringList(),
                        possibleShapes = obj.optJSONArray("possibleShapes").toStringList(),
                        minConfidence = obj.optDouble("minConfidence", defaultThreshold.toDouble()).toFloat(),
                        expectedNeighbors = obj.optJSONArray("expectedNeighbors").toStringList(),
                        previousState = obj.optString("previousState", ""),
                        nextState = obj.optString("nextState", ""),
                        allowedAction = obj.optString("allowedAction", ""),
                        verificationMethod = obj.optString("verificationMethod", "")
                    )
                )
            }
        }
        return RecognitionRulesConfig(
            version = version,
            confidenceThresholdDefault = defaultThreshold,
            excludedContainers = excludedContainers,
            rules = rules
        )
    }

    fun defaultConfig(): RecognitionRulesConfig = RecognitionRulesConfig(
        version = "1.0.0",
        confidenceThresholdDefault = 0.72f,
        excludedContainers = listOf(
            "Comptes à découvrir",
            "comptes a decouvrir",
            "Suggested for you",
            "Suggestions",
            "Similar accounts"
        ),
        rules = listOf(
            RecognitionRule(
                stateName = "SECURITY_CHECK_OR_CAPTCHA",
                description = "Contrôle de sécurité, CAPTCHA ou connexion requise",
                textExpressions = listOf(
                    "captcha", "je ne suis pas un robot", "i am not a robot",
                    "verification de securite", "security check", "session expiree",
                    "session expired", "connectez-vous", "se connecter", "log in", "sign in"
                ),
                excludedTextExpressions = emptyList(),
                languages = listOf("fr", "en"),
                indicativeColors = listOf("#EF4444", "#F59E0B"),
                possibleShapes = listOf("modal", "card"),
                minConfidence = 0.70f,
                expectedNeighbors = emptyList(),
                previousState = "ANY",
                nextState = "STOPPED",
                allowedAction = "SAFE_STOP_AND_NOTIFY_USER",
                verificationMethod = "SECURITY_KEYWORD_MATCH"
            ),
            RecognitionRule(
                stateName = "HOURLY_RATE_LIMIT_PAUSE",
                description = "Pause horaire affichée sur le site",
                textExpressions = listOf(
                    "une pause pour proteger vos comptes",
                    "limite horaire atteinte",
                    "aucune tache en ce moment",
                    "hourly limit reached",
                    "take a break"
                ),
                excludedTextExpressions = emptyList(),
                languages = listOf("fr", "en"),
                indicativeColors = listOf("#F97316", "#F59E0B"),
                possibleShapes = listOf("card", "badge"),
                minConfidence = 0.75f,
                expectedNeighbors = listOf("min", "Associez un compte"),
                previousState = "TASK_LIST",
                nextState = "PAUSED",
                allowedAction = "ENTER_COOLDOWN_PAUSE",
                verificationMethod = "TIMER_AND_LIMIT_TEXT_MATCH"
            ),
            RecognitionRule(
                stateName = "TASK_UNAVAILABLE_TAKEN",
                description = "Toutes les places sont prises",
                textExpressions = listOf(
                    "toutes les places sont prises",
                    "quelqu'un vient de prendre la derniere place",
                    "tache suivante",
                    "all spots taken",
                    "next task"
                ),
                excludedTextExpressions = emptyList(),
                languages = listOf("fr", "en"),
                indicativeColors = listOf("#92400E", "#EA580C", "#F59E0B"),
                possibleShapes = listOf("banner", "wide_pill"),
                minConfidence = 0.75f,
                expectedNeighbors = listOf("Tâche suivante"),
                previousState = "TASK_AVAILABLE",
                nextState = "TASK_LIST",
                allowedAction = "ADVANCE_TO_NEXT_TASK",
                verificationMethod = "WARNING_BANNER_AND_NEXT_CTA"
            ),
            RecognitionRule(
                stateName = "TASK_COUNTDOWN_WAIT",
                description = "Bouton en attente ou vérification",
                textExpressions = listOf(
                    "commencer dans", "starting in", "verification...", "verifying...", "chargement"
                ),
                excludedTextExpressions = emptyList(),
                languages = listOf("fr", "en"),
                indicativeColors = listOf("#22252C", "#2A2E37"),
                possibleShapes = listOf("wide_pill", "rounded_rect"),
                minConfidence = 0.75f,
                expectedNeighbors = listOf("RÉCOMPENSE", "COMPTE"),
                previousState = "TASK_DETAILS",
                nextState = "TASK_AVAILABLE",
                allowedAction = "WAIT_WITH_TIMEOUT",
                verificationMethod = "TEXT_AND_DISABLED_STATE"
            ),
            RecognitionRule(
                stateName = "PROFILE_ALREADY_SUBSCRIBED",
                description = "Profil cible déjà suivi",
                textExpressions = listOf(
                    "suivi(e)", "suivi", "suivie", "abonne", "abonnee",
                    "abonne(e)", "following", "followed", "subscribed", "demande envoyee", "requested"
                ),
                excludedTextExpressions = listOf("abonnes", "followers", "abonnements", "s'abonner", "suivre"),
                languages = listOf("fr", "en"),
                indicativeColors = listOf("#262626", "#363636"),
                possibleShapes = listOf("pill", "rounded_rect"),
                minConfidence = 0.78f,
                expectedNeighbors = listOf("Envoyer un message", "Message"),
                previousState = "TASK_IN_PROGRESS",
                nextState = "TASK_ALREADY_DONE",
                allowedAction = "RETURN_TO_TASK_VERIFICATION",
                verificationMethod = "DOUBLE_CHECK_TEXT_AND_CONTROL_STATE"
            ),
            RecognitionRule(
                stateName = "PROFILE_NOT_SUBSCRIBED",
                description = "Profil cible non encore suivi",
                textExpressions = listOf("suivre", "follow", "s'abonner", "sabonner", "subscribe"),
                excludedTextExpressions = listOf("suivi", "suivie", "following", "followed", "abonne", "abonnee", "subscribed", "abonnes"),
                languages = listOf("fr", "en"),
                indicativeColors = listOf("#3B5BFF", "#4150F7", "#0095F6"),
                possibleShapes = listOf("pill", "rounded_rect", "wide_button"),
                minConfidence = 0.78f,
                expectedNeighbors = listOf("Envoyer un message", "Message", "publications", "posts"),
                previousState = "TASK_IN_PROGRESS",
                nextState = "ACTION_REQUIRES_CONFIRMATION",
                allowedAction = "REQUEST_HUMAN_CONFIRMATION_OR_DEMO_CLICK",
                verificationMethod = "TEXT_AND_COLOR_AND_NEIGHBOR_CHECK"
            ),
            RecognitionRule(
                stateName = "TASK_IN_PROGRESS_VERIFY",
                description = "Tâche commencée prête pour vérification",
                textExpressions = listOf("verifier mon abonnement", "verify my follow", "tache commencee", "en cours"),
                excludedTextExpressions = listOf("verification..."),
                languages = listOf("fr", "en"),
                indicativeColors = listOf("#EA580C", "#F97316"),
                possibleShapes = listOf("wide_pill", "badge"),
                minConfidence = 0.76f,
                expectedNeighbors = listOf("Annuler la tâche", "Le lien ne fonctionne pas"),
                previousState = "TASK_RESERVED",
                nextState = "ACTION_VERIFYING",
                allowedAction = "OPEN_PROFILE_OR_VERIFY",
                verificationMethod = "LINK_AND_BADGE_AND_CTA_CHECK"
            ),
            RecognitionRule(
                stateName = "TASK_AVAILABLE_CTA",
                description = "Bouton de démarrage actif",
                textExpressions = listOf("commencer", "start task", "start"),
                excludedTextExpressions = listOf("commencer dans", "starting in", "toutes les places sont prises"),
                languages = listOf("fr", "en"),
                indicativeColors = listOf("#EA580C", "#F97316"),
                possibleShapes = listOf("wide_pill", "rounded_rect"),
                minConfidence = 0.76f,
                expectedNeighbors = listOf("Ouvrez le profil et suivez-le", "Confirmez votre abonnement"),
                previousState = "TASK_DETAILS",
                nextState = "TASK_RESERVED",
                allowedAction = "START_TASK",
                verificationMethod = "ENABLED_AND_COLOR_AND_TEXT_CHECK"
            ),
            RecognitionRule(
                stateName = "TASK_LIST_PAGE",
                description = "Liste des tâches pr.social/tasks",
                textExpressions = listOf("taches", "tasks", "les mieux payees", "abonnement sur instagram", "places :", "autres reseaux"),
                excludedTextExpressions = listOf("limite horaire atteinte", "aucune tache en ce moment"),
                languages = listOf("fr", "en"),
                indicativeColors = listOf("#0B0E14", "#151921", "#F97316"),
                possibleShapes = listOf("list_card", "row_item"),
                minConfidence = 0.70f,
                expectedNeighbors = listOf("Accueil", "Mes tâches", "Portefeuille"),
                previousState = "BROWSER_OPENING",
                nextState = "TASK_DETAILS",
                allowedAction = "SELECT_AVAILABLE_TASK",
                verificationMethod = "DOMAIN_AND_MULTI_TEXT_MATCH"
            ),
            RecognitionRule(
                stateName = "TASK_COMPLETED_CONFIRMATION",
                description = "Confirmation explicite de tâche terminée affichée après vérification",
                textExpressions = listOf("tache confirmee", "task confirmed", "tache terminee", "task completed"),
                excludedTextExpressions = listOf("annuler", "cancel"),
                languages = listOf("fr", "en"),
                indicativeColors = listOf("#22C55E", "#4ADE80", "#10B981"),
                possibleShapes = listOf("badge", "banner"),
                minConfidence = 0.76f,
                expectedNeighbors = listOf("Commencer", "$0."),
                previousState = "ACTION_VERIFYING",
                nextState = "TASK_COMPLETED",
                allowedAction = "INCREMENT_CONFIRMED_COUNTER",
                verificationMethod = "POST_VERIFY_STATE_TRANSITION"
            ),
            RecognitionRule(
                stateName = "TASK_CANCEL_CONFIRM_DIALOG",
                description = "Modale de confirmation d'annulation — ne jamais cliquer sur Oui, annuler automatiquement",
                textExpressions = listOf("annuler cette tache", "garder la tache", "cancel this task", "keep task"),
                excludedTextExpressions = listOf("oui, annuler", "yes, cancel"),
                languages = listOf("fr", "en"),
                indicativeColors = listOf("#EF4444", "#262626"),
                possibleShapes = listOf("modal", "rounded_rect"),
                minConfidence = 0.75f,
                expectedNeighbors = listOf("Garder la tâche", "Oui, annuler"),
                previousState = "TASK_IN_PROGRESS",
                nextState = "ACTION_REQUIRES_CONFIRMATION",
                allowedAction = "PROTECT_FROM_ACCIDENTAL_CANCEL",
                verificationMethod = "CANCEL_GUARD_CHECK"
            )
        )
    )

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                add(getString(i))
            }
        }
    }
}
