package com.jarvis.assistant.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

object BatteryExemption {
    fun isUnrestricted(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * Opens Jarvis's own App info page. Samsung hides unrestricted apps from
     * Never auto sleeping apps, so that list is the wrong destination.
     */
    fun request(context: Context): String {
        val unrestricted = isUnrestricted(context)
        val opened = openFirst(context, intentsFor(context, unrestricted))
        return when {
            !opened -> "Could not open battery settings."
            unrestricted ->
                "Jarvis is already Unrestricted. Tap Battery to confirm, and turn off unused-app pause."
            else ->
                "Allow Jarvis to ignore battery optimizations, then set Battery to Unrestricted."
        }
    }

    private fun intentsFor(context: Context, unrestricted: Boolean): List<Intent> = buildList {
        if (!unrestricted) add(requestIgnoreIntent(context))
        add(appDetailsIntent(context))
        add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        add(Intent(Settings.ACTION_SETTINGS))
    }

    private fun requestIgnoreIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        )

    private fun appDetailsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        )

    private fun openFirst(context: Context, intents: List<Intent>): Boolean {
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
                continue
            }
        }
        return false
    }
}
