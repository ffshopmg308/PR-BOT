package com.example.engine.recognition

import android.graphics.Bitmap
import android.graphics.Color
import com.example.domain.model.AccessibilityElementSnapshot
import com.example.domain.model.BoundingRect
import com.example.domain.model.ButtonShape
import com.example.domain.model.DetectionSource
import com.example.domain.model.OcrBlock
import com.example.domain.model.VisualButtonCandidate
import com.example.domain.model.VisualColorTone
import kotlin.math.abs

class VisualButtonAnalyzer {

    fun classifyShape(bounds: BoundingRect, screenWidth: Int): ButtonShape {
        if (bounds.width <= 0 || bounds.height <= 0) return ButtonShape.UNKNOWN
        val ratio = bounds.aspectRatio
        val widthPct = if (screenWidth > 0) bounds.width.toFloat() / screenWidth.toFloat() else 0f
        return when {
            widthPct >= 0.70f && ratio >= 4.0f -> ButtonShape.WIDE_PILL
            ratio >= 2.2f -> ButtonShape.PILL
            ratio in 1.1f..2.2f -> ButtonShape.ROUNDED_RECT
            bounds.height in 20..70 && widthPct < 0.35f -> ButtonShape.BADGE
            else -> ButtonShape.ROUNDED_RECT
        }
    }

    fun classifyColor(argb: Int): VisualColorTone {
        val r = Color.red(argb)
        val g = Color.green(argb)
        val b = Color.blue(argb)

        return when {
            // Orange CTA (#EA580C, #F97316)
            r >= 190 && g in 65..155 && b <= 65 -> VisualColorTone.ORANGE_PRIMARY
            // Blue Follow CTA (#3B5BFF, #4150F7, #0095F6)
            b >= 170 && r <= 95 && g in 55..175 -> VisualColorTone.BLUE_ACTION
            // Amber warning banner
            r in 120..245 && g in 80..180 && b <= 65 -> VisualColorTone.AMBER_WARNING
            // Red danger / security alert
            r >= 180 && g <= 80 && b <= 80 -> VisualColorTone.RED_DANGER
            // Dark muted button (#22252C, #262626)
            abs(r - g) < 18 && abs(g - b) < 18 && r in 18..90 -> VisualColorTone.DARK_MUTED_OR_DONE
            else -> VisualColorTone.NEUTRAL
        }
    }

    fun sampleRegionDominantTone(bitmap: Bitmap?, bounds: BoundingRect): VisualColorTone {
        if (bitmap == null || bounds.width <= 4 || bounds.height <= 4) return VisualColorTone.NEUTRAL
        val safeLeft = bounds.left.coerceIn(0, bitmap.width - 1)
        val safeRight = (bounds.right - 1).coerceIn(safeLeft, bitmap.width - 1)
        val safeTop = bounds.top.coerceIn(0, bitmap.height - 1)
        val safeBottom = (bounds.bottom - 1).coerceIn(safeTop, bitmap.height - 1)

        val stepX = ((safeRight - safeLeft) / 4).coerceAtLeast(1)
        val stepY = ((safeBottom - safeTop) / 4).coerceAtLeast(1)

        val counts = mutableMapOf<VisualColorTone, Int>()
        var y = safeTop
        while (y <= safeBottom) {
            var x = safeLeft
            while (x <= safeRight) {
                val tone = classifyColor(bitmap.getPixel(x, y))
                if (tone != VisualColorTone.NEUTRAL) {
                    counts[tone] = (counts[tone] ?: 0) + 1
                }
                x += stepX
            }
            y += stepY
        }
        return counts.maxByOrNull { it.value }?.key ?: VisualColorTone.NEUTRAL
    }

    fun buildCandidates(
        accessibilityElements: List<AccessibilityElementSnapshot>,
        ocrBlocks: List<OcrBlock>,
        excludedContainers: List<String>,
        screenWidth: Int,
        bitmap: Bitmap? = null
    ): List<VisualButtonCandidate> {
        val excludedYThreshold = findExcludedSectionStartY(accessibilityElements, ocrBlocks, excludedContainers)

        val candidates = mutableListOf<VisualButtonCandidate>()

        // 1. Accessibility elements that are clickable or look like action buttons
        for (node in accessibilityElements) {
            if (!node.isVisibleToUser) continue
            val label = node.text.ifBlank { node.contentDescription }.trim()
            if (label.isBlank()) continue
            val isButtonClass = node.className.contains("Button", ignoreCase = true) ||
                node.isClickable
            if (!isButtonClass && node.bounds.height !in 60..240) continue

            val tone = sampleRegionDominantTone(bitmap, node.bounds)
            val insideExcluded = isExcludedPosition(node.bounds, node.ancestorTexts, excludedContainers, excludedYThreshold)
            val normLabel = TextNormalizer.normalize(label)
            val visuallyDisabled = tone == VisualColorTone.DARK_MUTED_OR_DONE && (
                normLabel.startsWith("commencer") ||
                    normLabel.startsWith("start") ||
                    normLabel.startsWith("verification") ||
                    normLabel.startsWith("verifying")
                )

            candidates.add(
                VisualButtonCandidate(
                    label = label,
                    bounds = node.bounds,
                    shape = classifyShape(node.bounds, screenWidth),
                    colorTone = tone,
                    isEnabled = node.isEnabled && !visuallyDisabled,
                    isClickable = node.isClickable,
                    isInsideExcludedContainer = insideExcluded,
                    source = DetectionSource.ACCESSIBILITY
                )
            )
        }

        // 2. OCR blocks not already covered by an Accessibility candidate
        for (block in ocrBlocks) {
            val text = block.text.trim()
            if (text.isBlank()) continue
            val alreadyCovered = candidates.any {
                it.bounds.intersects(block.bounds) &&
                    TextNormalizer.normalize(it.label) == TextNormalizer.normalize(text)
            }
            if (alreadyCovered) continue

            val paddedBounds = BoundingRect(
                left = (block.bounds.left - 24).coerceAtLeast(0),
                top = (block.bounds.top - 16).coerceAtLeast(0),
                right = block.bounds.right + 24,
                bottom = block.bounds.bottom + 16
            )
            val tone = sampleRegionDominantTone(bitmap, paddedBounds)
            val insideExcluded = isExcludedPosition(block.bounds, emptyList(), excludedContainers, excludedYThreshold)

            // Distinguish interactive buttons from plain decorative text via tone, shape, or known CTA phrasing
            val looksInteractive = tone != VisualColorTone.NEUTRAL ||
                block.bounds.height in 28..180

            if (looksInteractive) {
                candidates.add(
                    VisualButtonCandidate(
                        label = text,
                        bounds = paddedBounds,
                        shape = classifyShape(paddedBounds, screenWidth),
                        colorTone = tone,
                        isEnabled = tone != VisualColorTone.DARK_MUTED_OR_DONE ||
                            !TextNormalizer.normalize(text).contains("verification..."),
                        isClickable = true,
                        isInsideExcludedContainer = insideExcluded,
                        source = DetectionSource.OCR
                    )
                )
            }
        }

        return candidates
    }

    private fun findExcludedSectionStartY(
        nodes: List<AccessibilityElementSnapshot>,
        ocrBlocks: List<OcrBlock>,
        excludedContainers: List<String>
    ): Int? {
        val normContainers = excludedContainers.map { TextNormalizer.normalize(it) }
        val nodeMatchY = nodes.firstOrNull { node ->
            val t = TextNormalizer.normalize(node.text.ifBlank { node.contentDescription })
            normContainers.any { c -> c.isNotEmpty() && t.contains(c) }
        }?.bounds?.top

        val ocrMatchY = ocrBlocks.firstOrNull { block ->
            val t = TextNormalizer.normalize(block.text)
            normContainers.any { c -> c.isNotEmpty() && t.contains(c) }
        }?.bounds?.top

        return listOfNotNull(nodeMatchY, ocrMatchY).minOrNull()
    }

    private fun isExcludedPosition(
        bounds: BoundingRect,
        ancestorTexts: List<String>,
        excludedContainers: List<String>,
        excludedYThreshold: Int?
    ): Boolean {
        val normContainers = excludedContainers.map { TextNormalizer.normalize(it) }
        if (ancestorTexts.any { anc ->
                val normAnc = TextNormalizer.normalize(anc)
                normContainers.any { c -> c.isNotEmpty() && normAnc.contains(c) }
            }
        ) {
            return true
        }
        if (excludedYThreshold != null && bounds.top > excludedYThreshold) {
            return true
        }
        return false
    }
}
