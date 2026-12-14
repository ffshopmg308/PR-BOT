package com.example.domain.model

data class BoundingRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = left + width / 2
    val centerY: Int get() = top + height / 2
    val aspectRatio: Float get() = if (height == 0) 0f else width.toFloat() / height.toFloat()

    fun contains(other: BoundingRect): Boolean =
        other.left >= left && other.right <= right && other.top >= top && other.bottom <= bottom

    fun intersects(other: BoundingRect): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top
}

enum class ButtonShape {
    PILL,
    WIDE_PILL,
    ROUNDED_RECT,
    BADGE,
    UNKNOWN
}

enum class VisualColorTone {
    ORANGE_PRIMARY,
    BLUE_ACTION,
    DARK_MUTED_OR_DONE,
    AMBER_WARNING,
    RED_DANGER,
    NEUTRAL
}

enum class ProfileFollowState(val labelFr: String) {
    NOT_SUBSCRIBED("Non abonné"),
    ALREADY_SUBSCRIBED("Déjà abonné"),
    UNAVAILABLE("Profil indisponible"),
    UNKNOWN("État inconnu")
}

data class AccessibilityElementSnapshot(
    val id: String,
    val text: String,
    val contentDescription: String,
    val className: String,
    val viewIdResourceName: String,
    val isClickable: Boolean,
    val isEnabled: Boolean,
    val isVisibleToUser: Boolean,
    val bounds: BoundingRect,
    val ancestorTexts: List<String> = emptyList()
)

data class OcrBlock(
    val text: String,
    val confidence: Float,
    val bounds: BoundingRect,
    val lines: List<String> = emptyList()
)

data class OcrResult(
    val fullText: String,
    val blocks: List<OcrBlock>,
    val averageConfidence: Float,
    val durationMs: Long,
    val fromCache: Boolean = false,
    val error: String? = null
)

data class VisualButtonCandidate(
    val label: String,
    val bounds: BoundingRect,
    val shape: ButtonShape,
    val colorTone: VisualColorTone,
    val isEnabled: Boolean,
    val isClickable: Boolean,
    val isInsideExcludedContainer: Boolean = false,
    val source: DetectionSource
)

enum class DetectionSource {
    ACCESSIBILITY,
    OCR,
    VISUAL_FUSED
}

data class RecognitionRule(
    val stateName: String,
    val description: String,
    val textExpressions: List<String>,
    val excludedTextExpressions: List<String>,
    val languages: List<String>,
    val indicativeColors: List<String>,
    val possibleShapes: List<String>,
    val minConfidence: Float,
    val expectedNeighbors: List<String>,
    val previousState: String,
    val nextState: String,
    val allowedAction: String,
    val verificationMethod: String
)

data class RecognitionRulesConfig(
    val version: String,
    val confidenceThresholdDefault: Float,
    val excludedContainers: List<String>,
    val rules: List<RecognitionRule>
)

data class ScreenSnapshot(
    val packageName: String,
    val domainOrUrl: String,
    val accessibilityElements: List<AccessibilityElementSnapshot>,
    val ocrResult: OcrResult?,
    val visualCandidates: List<VisualButtonCandidate> = emptyList(),
    val screenWidth: Int = 1080,
    val screenHeight: Int = 2400,
    val timestampMs: Long = System.currentTimeMillis()
)

data class RecognitionMatch(
    val ruleName: String,
    val detectedState: BotState,
    val matchedText: String,
    val targetCandidate: VisualButtonCandidate?,
    val profileFollowState: ProfileFollowState,
    val detectedHandle: String?,
    val confidence: Float,
    val evidence: List<String>,
    val decisionReason: String,
    val requiresHumanConfirmation: Boolean
)
