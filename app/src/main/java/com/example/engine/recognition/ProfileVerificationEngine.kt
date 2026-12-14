package com.example.engine.recognition

import com.example.domain.model.ProfileFollowState
import com.example.domain.model.RecognitionMatch
import com.example.domain.model.ScreenSnapshot

data class ProfileVerificationResult(
    val expectedHandle: String,
    val detectedHandle: String?,
    val handleMatches: Boolean,
    val followState: ProfileFollowState,
    val isDuplicateInHistory: Boolean,
    val isProfileUnavailable: Boolean,
    val isErrorPage: Boolean,
    val confidence: Float,
    val summaryFr: String
)

class ProfileVerificationEngine {

    private val unavailableMarkers = listOf(
        "page introuvable",
        "cette page n'est pas disponible",
        "utilisateur introuvable",
        "sorry, this page isn't available",
        "user not found",
        "account suspended",
        "compte introuvable"
    )

    private val errorMarkers = listOf(
        "erreur 404",
        "404 not found",
        "something went wrong",
        "une erreur est survenue",
        "impossible de charger",
        "le lien ne fonctionne pas"
    )

    fun verify(
        expectedHandle: String,
        snapshot: ScreenSnapshot,
        recognition: RecognitionMatch,
        previouslyConfirmedHandles: Set<String>
    ): ProfileVerificationResult {
        val normalizedExpected = normalizeHandle(expectedHandle)
        val allText = buildString {
            snapshot.accessibilityElements.forEach { append(it.text).append(' ').append(it.contentDescription).append(' ') }
            append(snapshot.ocrResult?.fullText.orEmpty())
        }
        val normalizedAll = TextNormalizer.normalize(allText)

        val isErrorPage = errorMarkers.any { normalizedAll.contains(TextNormalizer.normalize(it)) }
        val isUnavailable = unavailableMarkers.any { normalizedAll.contains(TextNormalizer.normalize(it)) }

        if (isUnavailable || isErrorPage) {
            return ProfileVerificationResult(
                expectedHandle = normalizedExpected,
                detectedHandle = recognition.detectedHandle,
                handleMatches = false,
                followState = ProfileFollowState.UNAVAILABLE,
                isDuplicateInHistory = false,
                isProfileUnavailable = isUnavailable,
                isErrorPage = isErrorPage,
                confidence = 0.90f,
                summaryFr = if (isUnavailable) {
                    "Profil cible $normalizedExpected introuvable ou indisponible."
                } else {
                    "Page d'erreur détectée lors de l'ouverture du profil."
                }
            )
        }

        // Check handle presence directly in top/header text or recognized handles
        val extractedHandles = TextNormalizer.extractHandles(allText).map { normalizeHandle(it) }
        val cleanExpectedNoAt = normalizedExpected.removePrefix("@")
        val handleMatched = extractedHandles.contains(normalizedExpected) ||
            normalizedAll.split(Regex("\\s+")).any { it.removePrefix("@") == cleanExpectedNoAt }

        val detectedHandle = extractedHandles.firstOrNull { it == normalizedExpected }
            ?: recognition.detectedHandle?.let { normalizeHandle(it) }
            ?: if (handleMatched) normalizedExpected else null

        val isDuplicate = previouslyConfirmedHandles.any { normalizeHandle(it) == normalizedExpected }

        // Never infer ALREADY_SUBSCRIBED from color alone: require text + control state corroboration
        val verifiedFollowState = when {
            isDuplicate -> ProfileFollowState.ALREADY_SUBSCRIBED
            recognition.profileFollowState == ProfileFollowState.ALREADY_SUBSCRIBED &&
                recognition.targetCandidate != null &&
                !recognition.targetCandidate.isInsideExcludedContainer -> ProfileFollowState.ALREADY_SUBSCRIBED
            recognition.profileFollowState == ProfileFollowState.NOT_SUBSCRIBED &&
                recognition.targetCandidate != null &&
                !recognition.targetCandidate.isInsideExcludedContainer -> ProfileFollowState.NOT_SUBSCRIBED
            else -> ProfileFollowState.UNKNOWN
        }

        val summary = when {
            !handleMatched -> "Profil ambigu: attendu $normalizedExpected, détecté ${detectedHandle ?: "aucun"}."
            isDuplicate -> "Doublon évité: $normalizedExpected est déjà confirmé dans l'historique local."
            verifiedFollowState == ProfileFollowState.ALREADY_SUBSCRIBED ->
                "Profil $normalizedExpected vérifié comme déjà suivi (${recognition.matchedText})."
            verifiedFollowState == ProfileFollowState.NOT_SUBSCRIBED ->
                "Profil $normalizedExpected vérifié comme non suivi (${recognition.matchedText})."
            else -> "État du profil $normalizedExpected incertain — vérification manuelle requise."
        }

        return ProfileVerificationResult(
            expectedHandle = normalizedExpected,
            detectedHandle = detectedHandle,
            handleMatches = handleMatched,
            followState = verifiedFollowState,
            isDuplicateInHistory = isDuplicate,
            isProfileUnavailable = false,
            isErrorPage = false,
            confidence = if (handleMatched) recognition.confidence else (recognition.confidence * 0.5f),
            summaryFr = summary
        )
    }

    fun normalizeHandle(raw: String): String {
        val cleaned = raw.trim().lowercase().removePrefix("@")
        return if (cleaned.isEmpty()) "" else "@$cleaned"
    }
}
