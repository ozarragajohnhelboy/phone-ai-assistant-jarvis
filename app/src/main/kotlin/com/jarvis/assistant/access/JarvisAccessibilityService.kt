package com.jarvis.assistant.access

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import com.jarvis.assistant.core.JarvisStatus
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * System-bound service for gestures and later UI inspection.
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

    private suspend fun dispatchSwipeUp(): Boolean = suspendCancellableCoroutine { cont ->
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val fromY = metrics.heightPixels * 0.86f
        val toY = metrics.heightPixels * 0.22f
        val path = Path().apply {
            moveTo(x, fromY)
            lineTo(x, toY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, 450)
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

    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    private companion object {
        const val GESTURE_TIMEOUT_MS = 2_500L
    }
}
