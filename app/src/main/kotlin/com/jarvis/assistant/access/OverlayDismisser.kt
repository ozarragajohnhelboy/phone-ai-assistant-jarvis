package com.jarvis.assistant.access

import com.jarvis.assistant.core.JarvisStatus
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay

/**
 * Closes ads and popups that live in a separate window above the app.
 * rootInActiveWindow never sees those layers, so this walks every window.
 */
@Singleton
class OverlayDismisser @Inject constructor(
    private val hub: AccessibilityHub,
    private val status: JarvisStatus,
) {
    suspend fun dismiss(): String {
        val service = hub.service ?: return "Enable Jarvis in Accessibility settings first."
        val before = overlayPackages(service)
        if (tapLabeled(service)) {
            delay(SETTLE_MS)
            if (overlayPackages(service) != before || before.isEmpty()) {
                status.log("Dismissed labeled popup")
                return "Closed the popup."
            }
        }
        service.goBack()
        delay(SETTLE_MS)
        if (overlayGone(service, before)) {
            status.log("Dismissed popup with back")
            return "Closed the popup."
        }
        val metrics = service.resources.displayMetrics
        for ((fx, fy) in CORNERS) {
            val ok = service.tapPoint(metrics.widthPixels * fx, metrics.heightPixels * fy)
            if (!ok) continue
            delay(SETTLE_MS)
            if (overlayGone(service, before)) {
                status.log("Dismissed popup at $fx,$fy")
                return "Closed the popup."
            }
        }
        status.log("Popup dismiss failed")
        return "I couldn't find a close control on that popup."
    }

    suspend fun tapLabeled(service: JarvisAccessibilityService): Boolean {
        val screen = service.snapshotScreen() ?: return false
        val node = screen.nodes.firstOrNull { it.overlay && DismissLabels.matches(it.label) }
            ?: screen.nodes.firstOrNull { DismissLabels.matches(it.label) }
            ?: return false
        return service.clickNode(node.index, node.label)
    }

    private suspend fun overlayPackages(service: JarvisAccessibilityService): List<String> =
        service.snapshotScreen()?.overlayPackages.orEmpty()

    private suspend fun overlayGone(
        service: JarvisAccessibilityService,
        before: List<String>,
    ): Boolean {
        val now = overlayPackages(service)
        if (before.isEmpty()) return now.isEmpty()
        return now.none { it in before }
    }

    private companion object {
        const val SETTLE_MS = 500L
        val CORNERS = listOf(
            0.93f to 0.07f,
            0.07f to 0.07f,
            0.50f to 0.86f,
            0.93f to 0.14f,
        )
    }
}
