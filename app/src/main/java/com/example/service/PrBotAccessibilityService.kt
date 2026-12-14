package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.domain.model.AccessibilityElementSnapshot
import com.example.domain.model.BoundingRect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class PrBotAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var lastAnalysisTimestampMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        serviceInfo = serviceInfo.apply {
            flags = flags or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        }
        BotCoordinator.getOrNull()?.onAccessibilityStatusChanged(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val coordinator = BotCoordinator.getOrNull() ?: return
        val interval = coordinator.currentAnalysisIntervalMs()
        val now = System.currentTimeMillis()
        if (now - lastAnalysisTimestampMs < interval) return
        lastAnalysisTimestampMs = now

        val root = rootInActiveWindow ?: return
        val packageName = root.packageName?.toString().orEmpty()
        // Ignore our own app UI to prevent self-analysis feedback loops
        if (packageName == applicationContext.packageName) return

        val nodes = mutableListOf<AccessibilityElementSnapshot>()
        val detectedUrl = extractNodesAndUrl(root, nodes, emptyList())

        serviceScope.launch {
            val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && coordinator.shouldRunOcrNow()) {
                captureScreenshotCompat()
            } else {
                null
            }
            coordinator.onLiveScreenData(
                packageName = packageName,
                domainOrUrl = detectedUrl ?: packageName,
                nodes = nodes,
                screenshotBitmap = bitmap
            )
        }
    }

    override fun onInterrupt() {
        BotCoordinator.getOrNull()?.onAccessibilityStatusChanged(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) instance = null
        serviceScope.cancel()
        BotCoordinator.getOrNull()?.onAccessibilityStatusChanged(false)
    }

    fun performClickAtBounds(targetBounds: BoundingRect): Boolean {
        val root = rootInActiveWindow ?: return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var bestNode: AccessibilityNodeInfo? = null
        var bestArea = Long.MAX_VALUE
        val targetCenterX = targetBounds.centerX
        val targetCenterY = targetBounds.centerY

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val nodeBounds = BoundingRect(rect.left, rect.top, rect.right, rect.bottom)
            val area = nodeBounds.width.toLong() * nodeBounds.height.toLong()
            val containsCenter = targetCenterX in rect.left..rect.right && targetCenterY in rect.top..rect.bottom

            if (node.isClickable && node.isEnabled && node.isVisibleToUser &&
                nodeBounds.intersects(targetBounds) &&
                (containsCenter || bestNode == null) &&
                area in 1 until bestArea
            ) {
                bestNode = node
                bestArea = area
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return bestNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    private fun extractNodesAndUrl(
        root: AccessibilityNodeInfo,
        out: MutableList<AccessibilityElementSnapshot>,
        ancestors: List<String>
    ): String? {
        var foundUrl: String? = null
        val rect = Rect()
        root.getBoundsInScreen(rect)
        val text = root.text?.toString().orEmpty()
        val desc = root.contentDescription?.toString().orEmpty()
        val resId = root.viewIdResourceName.orEmpty()

        if (resId.contains("url_bar", ignoreCase = true) ||
            resId.contains("url_field", ignoreCase = true) ||
            resId.contains("mozac_browser_toolbar_url_view", ignoreCase = true) ||
            text.contains("pr.social", ignoreCase = true) ||
            text.contains("instagram.com", ignoreCase = true) ||
            text.contains("127.0.0.1") ||
            text.contains("localhost", ignoreCase = true)
        ) {
            if (text.isNotBlank()) foundUrl = text
        }

        if ((text.isNotBlank() || desc.isNotBlank() || root.isClickable) && out.size < 120) {
            out.add(
                AccessibilityElementSnapshot(
                    id = "${resId}_${out.size}",
                    text = text,
                    contentDescription = desc,
                    className = root.className?.toString().orEmpty(),
                    viewIdResourceName = resId,
                    isClickable = root.isClickable,
                    isEnabled = root.isEnabled,
                    isVisibleToUser = root.isVisibleToUser,
                    bounds = BoundingRect(rect.left, rect.top, rect.right, rect.bottom),
                    ancestorTexts = ancestors
                )
            )
        }

        val nextAncestors = if (text.isNotBlank()) (ancestors + text).takeLast(3) else ancestors
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val childUrl = extractNodesAndUrl(child, out, nextAncestors)
            if (foundUrl == null && childUrl != null) foundUrl = childUrl
        }
        return foundUrl
    }

    private suspend fun captureScreenshotCompat(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val hwBuffer = screenshot.hardwareBuffer
                            val colorSpace = screenshot.colorSpace
                            val wrapped = Bitmap.wrapHardwareBuffer(hwBuffer, colorSpace)
                            val softwareCopy = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                            wrapped?.recycle()
                            hwBuffer.close()
                            if (cont.isActive) cont.resumeWith(Result.success(softwareCopy))
                        }

                        override fun onFailure(errorCode: Int) {
                            BotCoordinator.getOrNull()?.recordCaptureError("Code capture Android: $errorCode")
                            if (cont.isActive) cont.resumeWith(Result.success(null))
                        }
                    }
                )
            } catch (e: Exception) {
                BotCoordinator.getOrNull()?.recordCaptureError(e.localizedMessage ?: "Capture impossible")
                if (cont.isActive) cont.resumeWith(Result.success(null))
            }
        }
    }

    companion object {
        @Volatile
        var instance: PrBotAccessibilityService? = null
            private set

        fun isServiceEnabled(context: Context): Boolean {
            val expected = ComponentName(context, PrBotAccessibilityService::class.java).flattenToString()
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }
}
