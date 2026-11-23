package com.jarvis.assistant.apps

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.provider.Settings
import com.jarvis.assistant.access.AccessibilityHub
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface LaunchOutcome {
    data class Opened(val label: String) : LaunchOutcome
    data object NotFound : LaunchOutcome
    data object Blocked : LaunchOutcome
}

@Singleton
class AppLauncher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val hub: AccessibilityHub,
) {
    fun resolve(query: String): InstalledApp? {
        val q = AppNameMatcher.normalize(query)
        if (q.isEmpty()) return null
        return AppNameMatcher.find(q, launchable())
    }

    suspend fun launch(query: String): LaunchOutcome {
        val q = AppNameMatcher.normalize(query)
        if (q.isEmpty()) return LaunchOutcome.NotFound
        specialIntent(q)?.let { intent ->
            return start(intent, q.replaceFirstChar { it.uppercase() })
        }
        val match = AppNameMatcher.find(q, launchable()) ?: return LaunchOutcome.NotFound
        return start(match.intent, match.label)
    }

    /**
     * Starting an activity from the listening service is blocked while Jarvis
     * is in the background. The accessibility service is allowed to, and the
     * start must run on the main thread or Samsung leaves the app in Recents.
     */
    private suspend fun start(intent: Intent, label: String): LaunchOutcome {
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
        )
        val starter = hub.service ?: return LaunchOutcome.Blocked
        return try {
            withContext(Dispatchers.Main) { starter.startActivity(intent) }
            LaunchOutcome.Opened(label)
        } catch (_: SecurityException) {
            LaunchOutcome.Blocked
        } catch (_: Exception) {
            LaunchOutcome.NotFound
        }
    }

    private fun launchable(): List<InstalledApp> {
        val pm = context.packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(query, 0).map { info ->
            val label = info.loadLabel(pm).toString()
            InstalledApp(
                label = label,
                normalized = AppNameMatcher.normalize(label),
                packageName = info.activityInfo.packageName,
                intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    setClassName(info.activityInfo.packageName, info.activityInfo.name)
                },
            )
        }
    }

    private fun specialIntent(q: String): Intent? = when (q) {
        "settings", "setting", "settings app" -> Intent(Settings.ACTION_SETTINGS)
        "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        "phone", "dialer", "calls" -> Intent(Intent.ACTION_DIAL)
        else -> null
    }
}
