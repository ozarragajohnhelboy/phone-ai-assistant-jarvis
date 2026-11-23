package com.jarvis.assistant.apps

import android.app.ActivityManager
import android.content.Context
import com.jarvis.assistant.access.AccessibilityHub
import com.jarvis.assistant.access.JarvisAccessibilityService
import com.jarvis.assistant.access.OverlayDismisser
import com.jarvis.assistant.core.JarvisStatus
import com.jarvis.assistant.device.PlaybackControl
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay

/**
 * Stops playback, then removes the app from Recents. Home alone leaves
 * music apps playing in a foreground service.
 */
@Singleton
class AppCloser @Inject constructor(
    @ApplicationContext private val context: Context,
    private val hub: AccessibilityHub,
    private val apps: AppLauncher,
    private val playback: PlaybackControl,
    private val overlays: OverlayDismisser,
    private val status: JarvisStatus,
) {
    suspend fun close(spokenName: String?): String {
        val service = hub.service ?: return "Enable Jarvis in Accessibility settings first."
        val match = spokenName?.let { apps.resolve(it) }
        if (spokenName != null && match == null) return "I couldn't find $spokenName."
        val current = service.foregroundPackage()
        val pkg = match?.packageName ?: current
        val label = match?.label ?: spokenName ?: current.substringAfterLast('.')
        if (pkg in PROTECTED || pkg.isBlank()) return "There's no app open to close."
        if (match == null && current in PROTECTED) return "There's no app open to close."

        overlays.tapLabeled(service)
        playback.pause()
        delay(200)

        val recents = service.goRecents()
        delay(RECENTS_MS)
        var dismissed = false
        if (recents) {
            dismissed = swipeMatchingCard(service, match?.label ?: spokenName.orEmpty(), pkg)
            if (!dismissed && spokenName == null) {
                dismissed = service.swipeUpFromCenter()
            }
            if (!dismissed && spokenName != null) {
                dismissed = huntRecents(service, match?.label ?: spokenName, pkg)
            }
        }
        delay(400)
        service.goHome()
        killBackground(pkg)
        status.log(if (dismissed) "Closed $label" else "Closed $label from home")
        return "Closed $label."
    }

    private suspend fun huntRecents(
        service: JarvisAccessibilityService,
        name: String,
        pkg: String,
    ): Boolean {
        repeat(RECENTS_PAGES) {
            if (swipeMatchingCard(service, name, pkg)) return true
            service.swipeRecentsNext()
            delay(450)
        }
        return false
    }

    private suspend fun swipeMatchingCard(
        service: JarvisAccessibilityService,
        name: String,
        pkg: String,
    ): Boolean {
        val screen = service.snapshotScreen() ?: return false
        val needle = AppNameMatcher.normalize(name).ifBlank { pkg.substringAfterLast('.') }
        val node = screen.nodes
            .filter { AppNameMatcher.normalize(it.label).contains(needle) || needle in it.label.lowercase() }
            .maxByOrNull { it.label.length }
        if (node == null) return false
        return service.swipeDismissAt(node.index, node.label)
    }

    private fun killBackground(packageName: String) {
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        runCatching { am.killBackgroundProcesses(packageName) }
    }

    private companion object {
        const val RECENTS_MS = 800L
        const val RECENTS_PAGES = 4
        val PROTECTED = setOf(
            "com.jarvis.assistant",
            "com.sec.android.app.launcher",
            "com.google.android.apps.nexuslauncher",
            "com.android.systemui",
        )
    }
}
