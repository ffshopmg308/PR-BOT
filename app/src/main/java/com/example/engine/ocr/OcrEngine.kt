package com.example.engine.ocr

import android.graphics.Bitmap
import com.example.domain.model.BoundingRect
import com.example.domain.model.OcrBlock
import com.example.domain.model.OcrResult
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

interface OcrEngine {
    suspend fun recognize(bitmap: Bitmap, scaleFactor: Float = 1.0f): OcrResult
    fun isAvailable(): Boolean
    fun clearCache()
}

class MlKitOcrEngine : OcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    @Volatile
    private var lastFrameHash: Int? = null

    @Volatile
    private var lastCachedResult: OcrResult? = null

    @Volatile
    private var lastFailureMessage: String? = null

    override fun isAvailable(): Boolean = lastFailureMessage == null

    override fun clearCache() {
        lastFrameHash = null
        lastCachedResult = null
    }

    override suspend fun recognize(bitmap: Bitmap, scaleFactor: Float): OcrResult {
        val startMs = System.currentTimeMillis()
        val frameHash = computeQuickPerceptualHash(bitmap)

        // Skip redundant OCR when screen content has not changed
        if (frameHash == lastFrameHash) {
            lastCachedResult?.let { cached ->
                return cached.copy(
                    fromCache = true,
                    durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                )
            }
        }

        val targetBitmap = if (scaleFactor < 0.99f && scaleFactor > 0.25f) {
            val w = (bitmap.width * scaleFactor).toInt().coerceAtLeast(1)
            val h = (bitmap.height * scaleFactor).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }
        val invScale = if (targetBitmap !== bitmap) 1f / scaleFactor else 1f

        return suspendCancellableCoroutine { cont ->
            try {
                val inputImage = InputImage.fromBitmap(targetBitmap, 0)
                recognizer.process(inputImage)
                    .addOnSuccessListener { visionText ->
                        lastFailureMessage = null
                        val blocks = visionText.textBlocks.map { block ->
                            val box = block.boundingBox
                            val rect = if (box != null) {
                                BoundingRect(
                                    left = (box.left * invScale).toInt(),
                                    top = (box.top * invScale).toInt(),
                                    right = (box.right * invScale).toInt(),
                                    bottom = (box.bottom * invScale).toInt()
                                )
                            } else {
                                BoundingRect(0, 0, 0, 0)
                            }
                            val lineConfidences = block.lines.mapNotNull { line ->
                                @Suppress("DEPRECATION")
                                line.confidence
                            }
                            val avgLineConf = if (lineConfidences.isNotEmpty()) {
                                lineConfidences.average().toFloat()
                            } else {
                                0.85f
                            }
                            OcrBlock(
                                text = block.text,
                                confidence = avgLineConf.coerceIn(0f, 1f),
                                bounds = rect,
                                lines = block.lines.map { it.text }
                            )
                        }
                        val avgConf = if (blocks.isNotEmpty()) {
                            blocks.map { it.confidence }.average().toFloat()
                        } else {
                            0f
                        }
                        val result = OcrResult(
                            fullText = visionText.text,
                            blocks = blocks,
                            averageConfidence = avgConf,
                            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                            fromCache = false
                        )
                        lastFrameHash = frameHash
                        lastCachedResult = result
                        if (targetBitmap !== bitmap) targetBitmap.recycle()
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener { exc ->
                        lastFailureMessage = exc.localizedMessage ?: "Erreur OCR ML Kit"
                        if (targetBitmap !== bitmap) targetBitmap.recycle()
                        if (cont.isActive) {
                            cont.resume(
                                OcrResult(
                                    fullText = "",
                                    blocks = emptyList(),
                                    averageConfidence = 0f,
                                    durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                                    error = lastFailureMessage
                                )
                            )
                        }
                    }
            } catch (t: Throwable) {
                lastFailureMessage = t.localizedMessage ?: "ML Kit indisponible"
                if (targetBitmap !== bitmap) targetBitmap.recycle()
                if (cont.isActive) {
                    cont.resume(
                        OcrResult(
                            fullText = "",
                            blocks = emptyList(),
                            averageConfidence = 0f,
                            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                            error = lastFailureMessage
                        )
                    )
                }
            }
        }
    }

    /**
     * Samples a sparse 12x12 grid across the bitmap to detect unchanged screens
     * without running expensive OCR repeatedly.
     */
    private fun computeQuickPerceptualHash(bitmap: Bitmap): Int {
        var hash = 17
        val stepX = (bitmap.width / 12).coerceAtLeast(1)
        val stepY = (bitmap.height / 12).coerceAtLeast(1)
        var y = stepY / 2
        while (y < bitmap.height) {
            var x = stepX / 2
            while (x < bitmap.width) {
                hash = 31 * hash + (bitmap.getPixel(x, y) and 0xF0F0F0)
                x += stepX
            }
            y += stepY
        }
        return hash
    }
}
