package com.jarvis.assistant.platform

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import com.jarvis.assistant.MainActivity

/** Brings the UI forward after a wake word. Cannot bypass the lock-screen PIN. */
object WakePresentation {
    const val EXTRA_FROM_WAKE = "com.jarvis.assistant.FROM_WAKE"

    fun bringUiToFront(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
            )
            putExtra(EXTRA_FROM_WAKE, true)
        }
        context.startActivity(intent)
    }

    fun dismissKeyguardIfLocked(activity: android.app.Activity) {
        val keyguard = activity.getSystemService(KeyguardManager::class.java) ?: return
        if (!keyguard.isKeyguardLocked) return
        keyguard.requestDismissKeyguard(activity, null)
    }
}
