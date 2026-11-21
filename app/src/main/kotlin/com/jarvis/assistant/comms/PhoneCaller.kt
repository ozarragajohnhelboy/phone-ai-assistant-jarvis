package com.jarvis.assistant.comms

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.jarvis.assistant.access.AccessibilityHub
import com.jarvis.assistant.platform.FeaturePermissions
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class PhoneCaller @Inject constructor(
    @ApplicationContext private val context: Context,
    private val hub: AccessibilityHub,
) {
    suspend fun call(number: String): String {
        val canCall = FeaturePermissions.granted(context, Manifest.permission.CALL_PHONE)
        val action = if (canCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.fromParts("tel", number, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val starter = hub.service
            ?: return "Enable Jarvis in Accessibility settings so I can place the call."
        return try {
            withContext(Dispatchers.Main) { starter.startActivity(intent) }
            if (canCall) "Calling." else "Opening the dialer. I need call permission to place it myself."
        } catch (_: Exception) {
            "I couldn't start the call."
        }
    }
}
