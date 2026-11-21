package com.jarvis.assistant.device

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.jarvis.assistant.access.AccessibilityHub
import com.jarvis.assistant.ai.BrightnessMove
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

@Singleton
class BrightnessControl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val hub: AccessibilityHub,
) {
    suspend fun apply(move: BrightnessMove): String {
        if (!Settings.System.canWrite(context)) {
            openWriteSettings()
            return "Allow Jarvis to change system settings, then ask again."
        }
        val resolver = context.contentResolver
        try {
            Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
            val current = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            val next = when (move) {
                BrightnessMove.Up -> min(255, current + STEP)
                BrightnessMove.Down -> max(1, current - STEP)
                BrightnessMove.Max -> 255
                BrightnessMove.Min -> 8
            }
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, next)
        } catch (_: Exception) {
            return "I couldn't change brightness."
        }
        return when (move) {
            BrightnessMove.Up -> "Brighter."
            BrightnessMove.Down -> "Dimmer."
            BrightnessMove.Max -> "Brightness is at maximum."
            BrightnessMove.Min -> "Brightness is at minimum."
        }
    }

    private suspend fun openWriteSettings() {
        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = android.net.Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val starter = hub.service ?: return
        runCatching {
            withContext(Dispatchers.Main) { starter.startActivity(intent) }
        }
    }

    private companion object {
        const val STEP = 48
    }
}
