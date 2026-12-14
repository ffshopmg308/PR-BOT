package com.example.engine.recognition

import com.example.domain.model.BotState
import com.example.domain.model.BoundingRect
import com.example.domain.model.RecognitionMatch

data class StabilityVerdict(
    val isStable: Boolean,
    val consecutiveMatches: Int,
    val inClickCooldown: Boolean,
    val reasonFr: String
)

/**
 * Requires two consecutive coherent screen observations before authorizing an automated click,
 * and enforces a cooldown after each click to eliminate race conditions and double-clicks.
 */
class SnapshotStabilityGuard(
    private val requiredConsecutiveMatches: Int = 2,
    private val maxObservationGapMs: Long = 4_500L,
    private val postClickCooldownMs: Long = 3_500L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private var lastSignature: String? = null
    private var lastBounds: BoundingRect? = null
    private var lastObservedAtMs: Long = 0L
    private var consecutiveCount: Int = 0

    private var lastClickedSignature: String? = null
    private var lastClickAtMs: Long = 0L

    fun evaluate(match: RecognitionMatch): StabilityVerdict {
        val now = clockMs()
        val candidate = match.targetCandidate
        if (candidate == null || !candidate.isEnabled || !candidate.isClickable || candidate.isInsideExcludedContainer) {
            resetObservation()
            return StabilityVerdict(
                isStable = false,
                consecutiveMatches = 0,
                inClickCooldown = false,
                reasonFr = "Cible absente, désactivée ou dans une zone exclue"
            )
        }

        val sig = buildSignature(match.detectedState, candidate.label)
        val inCooldown = (sig == lastClickedSignature) && (now - lastClickAtMs) < postClickCooldownMs
        if (inCooldown) {
            return StabilityVerdict(
                isStable = false,
                consecutiveMatches = 0,
                inClickCooldown = true,
                reasonFr = "Anti-double-clic actif pour \"${candidate.label}\""
            )
        }

        val withinTimeWindow = (now - lastObservedAtMs) <= maxObservationGapMs
        val boundsConsistent = lastBounds?.intersects(candidate.bounds) == true

        if (sig == lastSignature && withinTimeWindow && boundsConsistent) {
            consecutiveCount += 1
        } else {
            lastSignature = sig
            lastBounds = candidate.bounds
            consecutiveCount = 1
        }
        lastObservedAtMs = now

        val stable = consecutiveCount >= requiredConsecutiveMatches
        return StabilityVerdict(
            isStable = stable,
            consecutiveMatches = consecutiveCount,
            inClickCooldown = false,
            reasonFr = if (stable) {
                "Stabilité confirmée ($consecutiveCount/$requiredConsecutiveMatches) pour \"${candidate.label}\""
            } else {
                "Vérification de stabilité en cours ($consecutiveCount/$requiredConsecutiveMatches) avant action"
            }
        )
    }

    fun recordClick(match: RecognitionMatch) {
        val label = match.targetCandidate?.label ?: match.matchedText
        lastClickedSignature = buildSignature(match.detectedState, label)
        lastClickAtMs = clockMs()
        resetObservation()
    }

    fun resetAll() {
        resetObservation()
        lastClickedSignature = null
        lastClickAtMs = 0L
    }

    private fun resetObservation() {
        lastSignature = null
        lastBounds = null
        lastObservedAtMs = 0L
        consecutiveCount = 0
    }

    private fun buildSignature(state: BotState, label: String): String {
        return "${state.name}::${TextNormalizer.normalize(label)}"
    }
}
