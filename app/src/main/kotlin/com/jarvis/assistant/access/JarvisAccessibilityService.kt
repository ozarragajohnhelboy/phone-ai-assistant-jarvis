package com.jarvis.assistant.access

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import com.jarvis.assistant.core.JarvisStatus
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * System-bound service for gestures and UI inspection.
 * Does not enter lock-screen PINs or passwords.
 */
@AndroidEntryPoint
class JarvisAccessibilityService : AccessibilityService() {

    @Inject lateinit var hub: AccessibilityHub
    @Inject lateinit var status: JarvisStatus

    private val main = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        hub.attach(this)
        status.setAccessibility(true)
        status.log("Accessibility connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        hub.detach(this)
        status.setAccessibility(false)
        status.log("Accessibility disconnected")
        super.onDestroy()
    }

    suspend fun swipeUp(): Boolean =
        withTimeoutOrNull(GESTURE_TIMEOUT_MS) { dispatchSwipeUp() } ?: false

    private suspend fun dispatchSwipeUp(): Boolean {
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val fromY = metrics.heightPixels * 0.86f
        val toY = metrics.heightPixels * 0.22f
        return dispatchSwipe(x, fromY, x, toY, 450)
    }

    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    suspend fun describeScreen(): String = withContext(Dispatchers.Main) {
        val root = rootInActiveWindow ?: return@withContext ""
        try {
            ScreenInspector.visibleTexts(root).joinToString(". ")
        } finally {
            root.recycle()
        }
    }

    suspend fun tapByText(label: String): Boolean = withContext(Dispatchers.Main) {
        val root = rootInActiveWindow ?: return@withContext false
        val bounds = try {
            ScreenInspector.findLabelBounds(root, label)
        } finally {
            root.recycle()
        } ?: return@withContext false
        tapBounds(bounds)
    }

    suspend fun scrollScreen(down: Boolean): Boolean {
        val scrolled = withContext(Dispatchers.Main) {
            val root = rootInActiveWindow ?: return@withContext false
            try {
                ScreenInspector.scroll(root, down)
            } finally {
                root.recycle()
            }
        }
        if (scrolled) return true
        return swipeVertical(down)
    }

    private suspend fun tapBounds(bounds: Rect): Boolean {
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        return withTimeoutOrNull(GESTURE_TIMEOUT_MS) { dispatchTap(x, y) } ?: false
    }

    private suspend fun swipeVertical(down: Boolean): Boolean =
        withTimeoutOrNull(GESTURE_TIMEOUT_MS) {
            val metrics = resources.displayMetrics
            val x = metrics.widthPixels / 2f
            val fromY = if (down) metrics.heightPixels * 0.35f else metrics.heightPixels * 0.72f
            val toY = if (down) metrics.heightPixels * 0.72f else metrics.heightPixels * 0.28f
            dispatchSwipe(x, fromY, x, toY, 380)
        } ?: false

    private suspend fun dispatchTap(x: Float, y: Float): Boolean = suspendCancellableCoroutine { cont ->
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 80)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        main.post {
            val queued = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null,
            )
            if (!queued && cont.isActive) cont.resume(false)
        }
    }

    private suspend fun dispatchSwipe(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        durationMs: Long,
    ): Boolean = suspendCancellableCoroutine { cont ->
        val path = Path().apply {
            moveTo(fromX, fromY)
            lineTo(toX, toY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        main.post {
            val queued = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null,
            )
            if (!queued && cont.isActive) cont.resume(false)
        }
    }

    private companion object {
        const val GESTURE_TIMEOUT_MS = 2_500L
    }
}
