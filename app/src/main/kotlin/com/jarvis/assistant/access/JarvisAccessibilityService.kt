package com.jarvis.assistant.access

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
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

    fun goRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    fun foregroundPackage(): String = rootInActiveWindow?.packageName?.toString().orEmpty()

    suspend fun describeScreen(): String = useLayers { layers ->
        layers.flatMap { ScreenInspector.visibleTexts(it.root) }.distinct().joinToString(". ")
    }

    suspend fun tapByText(label: String): Boolean {
        var bounds: Rect? = null
        useLayers { layers ->
            for (layer in layers) {
                bounds = ScreenInspector.findLabelBounds(layer.root, label)
                if (bounds != null) break
            }
        }
        return bounds?.let { tapBounds(it) } ?: false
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

    suspend fun snapshotScreen(): ScreenSnapshot? = useLayers { layers ->
        if (layers.isEmpty()) null else ScreenInspector.snapshot(layers)
    }

    /** Taps the element from a snapshot; falls back to a screen tap when no click action exists. */
    suspend fun clickNode(index: Int, label: String): Boolean {
        var fallback: Rect? = null
        val handled = useLayers { layers ->
            var clicked = false
            val found = ScreenInspector.withNode(layers, index, label) { node ->
                clicked = ScreenInspector.click(node)
                if (!clicked) fallback = ScreenInspector.boundsOf(node)
            }
            found && clicked
        }
        if (handled) return true
        val bounds = fallback ?: return false
        if (bounds.width() <= 4 || bounds.height() <= 4) return false
        return tapBounds(bounds)
    }

    suspend fun typeIntoNode(index: Int, label: String, text: String, submit: Boolean): Boolean =
        useLayers { layers ->
            var ok = false
            ScreenInspector.withNode(layers, index, label) { node ->
                ok = ScreenInspector.setText(node, text, submit)
            }
            ok
        }

    suspend fun swipeDismissAt(index: Int, label: String): Boolean {
        var bounds: Rect? = null
        useLayers { layers ->
            ScreenInspector.withNode(layers, index, label) { node ->
                bounds = ScreenInspector.boundsOf(node)
            }
        }
        val card = bounds ?: return false
        return swipeDismissOn(card)
    }

    suspend fun tapPoint(x: Float, y: Float): Boolean =
        withTimeoutOrNull(GESTURE_TIMEOUT_MS) { dispatchTap(x, y) } ?: false

    suspend fun swipeUpFromCenter(): Boolean {
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val fromY = metrics.heightPixels * 0.62f
        val toY = metrics.heightPixels * 0.18f
        return withTimeoutOrNull(GESTURE_TIMEOUT_MS) { dispatchSwipe(x, fromY, x, toY, 380) } ?: false
    }

    suspend fun swipeRecentsNext(): Boolean {
        val metrics = resources.displayMetrics
        val y = metrics.heightPixels * 0.55f
        val fromX = metrics.widthPixels * 0.78f
        val toX = metrics.widthPixels * 0.22f
        return withTimeoutOrNull(GESTURE_TIMEOUT_MS) { dispatchSwipe(fromX, y, toX, y, 320) } ?: false
    }

    private suspend fun swipeDismissOn(bounds: Rect): Boolean {
        val metrics = resources.displayMetrics
        val x = bounds.exactCenterX().coerceIn(40f, metrics.widthPixels - 40f)
        val startY = (bounds.bottom + metrics.heightPixels * 0.10f)
            .coerceAtMost(metrics.heightPixels * 0.70f)
            .coerceAtLeast(bounds.exactCenterY().coerceAtLeast(metrics.heightPixels * 0.35f))
        val endY = (startY - metrics.heightPixels * 0.48f).coerceAtLeast(36f)
        return withTimeoutOrNull(GESTURE_TIMEOUT_MS) { dispatchSwipe(x, startY, x, endY, 380) } ?: false
    }

    private suspend fun <T> useLayers(block: (List<WindowLayer>) -> T): T = withContext(Dispatchers.Main) {
        val layers = collectLayers()
        try {
            block(layers)
        } finally {
            if (Build.VERSION.SDK_INT < 33) layers.forEach { it.root.recycle() }
        }
    }

    private fun collectLayers(): List<WindowLayer> {
        val windows = windows
        if (windows.isNullOrEmpty()) {
            val root = rootInActiveWindow ?: return emptyList()
            return listOf(WindowLayer(root.packageName?.toString().orEmpty(), false, true, root))
        }
        val focusedPkg = rootInActiveWindow?.packageName?.toString()
        val layers = ArrayList<WindowLayer>()
        for (window in windows) {
            if (window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
            if (window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue
            val root = window.root ?: continue
            val pkg = root.packageName?.toString().orEmpty()
            val overlay = window.type == AccessibilityWindowInfo.TYPE_SYSTEM ||
                (focusedPkg != null && pkg.isNotEmpty() && pkg != focusedPkg)
            layers += WindowLayer(pkg, overlay, window.isFocused, root)
        }
        if (layers.isNotEmpty()) return layers
        val root = rootInActiveWindow ?: return emptyList()
        return listOf(WindowLayer(root.packageName?.toString().orEmpty(), false, true, root))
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
