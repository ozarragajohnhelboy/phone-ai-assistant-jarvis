package com.jarvis.assistant.access

import android.content.Context
import android.content.Intent
import android.provider.Settings

object AccessibilitySettings {
    fun open(context: Context): String {
        return try {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            "Opened Accessibility settings. Enable Jarvis."
        } catch (_: Exception) {
            "Could not open Accessibility settings."
        }
    }
}
