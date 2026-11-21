package com.jarvis.assistant.comms

import android.content.Intent
import android.net.Uri
import com.jarvis.assistant.access.AccessibilityHub
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Singleton
class WhatsAppSender @Inject constructor(
    @ApplicationContext private val context: Context,
    private val hub: AccessibilityHub,
) {
    suspend fun send(number: String, body: String): String {
        if (!whatsAppInstalled()) return "WhatsApp is not installed."
        val digits = internationalDigits(number)
        val uri = Uri.parse("https://wa.me/$digits?text=${Uri.encode(body)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val starter = hub.service
            ?: return "Enable Jarvis in Accessibility settings so I can open WhatsApp."
        val launched = try {
            withContext(Dispatchers.Main) { starter.startActivity(intent) }
            true
        } catch (_: Exception) {
            false
        }
        if (!launched) return "I couldn't open WhatsApp."
        delay(SEND_WAIT_MS)
        val tapped = hub.service?.tapByText("Send") == true ||
            hub.service?.tapByText("Ipadala") == true
        return if (tapped) "Sent on WhatsApp."
        else "Opened WhatsApp with the message. Tap send if it is still there."
    }

    private fun whatsAppInstalled(): Boolean {
        val pm = context.packageManager
        return listOf("com.whatsapp", "com.whatsapp.w4b").any { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }
    }

    private fun internationalDigits(number: String): String {
        val digits = number.filter { it.isDigit() }
        return when {
            digits.startsWith("63") -> digits
            digits.startsWith("0") && digits.length == 11 -> "63" + digits.drop(1)
            else -> digits
        }
    }

    private companion object {
        const val SEND_WAIT_MS = 1_600L
    }
}
