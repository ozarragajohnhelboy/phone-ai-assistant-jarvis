package com.jarvis.assistant.comms

import android.Manifest
import android.content.Context
import android.os.Build
import android.telephony.SmsManager
import com.jarvis.assistant.platform.FeaturePermissions
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SmsSender @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun send(number: String, body: String): String {
        if (!FeaturePermissions.granted(context, Manifest.permission.SEND_SMS)) {
            return "I need SMS permission. Open Jarvis and tap ARM LISTENER to grant it."
        }
        return try {
            smsManager().sendTextMessage(number, null, body, null, null)
            "Sent."
        } catch (_: Exception) {
            "I couldn't send that text."
        }
    }

    @Suppress("DEPRECATION")
    private fun smsManager(): SmsManager {
        return if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
        } else {
            SmsManager.getDefault()
        }
    }
}
