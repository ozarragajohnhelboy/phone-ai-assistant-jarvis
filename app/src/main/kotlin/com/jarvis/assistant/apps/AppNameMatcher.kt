package com.jarvis.assistant.apps

import android.content.Intent

data class InstalledApp(
    val label: String,
    val normalized: String,
    val packageName: String,
    val intent: Intent,
)

/** Maps a spoken app name ("google chrome", "buksan ang messenger") to an installed app. */
object AppNameMatcher {

    fun normalize(value: String): String =
        value.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    fun find(spoken: String, apps: List<InstalledApp>): InstalledApp? {
        val q = normalize(spoken)
        if (q.isEmpty()) return null
        val words = q.split(' ')

        apps.firstOrNull { it.normalized == q }?.let { return it }

        ALIASES.entries
            .filter { containsAll(words, it.key.split(' ')) }
            .maxByOrNull { it.key.length }
            ?.let { alias ->
                apps.firstOrNull { it.packageName == alias.value }?.let { return it }
            }

        apps.filter { it.normalized.length >= MIN_LABEL && containsAll(words, it.normalized.split(' ')) }
            .maxByOrNull { it.normalized.length }
            ?.let { return it }

        apps.firstOrNull { it.normalized.startsWith(q) }?.let { return it }
        return apps.firstOrNull { q.length >= MIN_LABEL && q in it.normalized }
    }

    private fun containsAll(spoken: List<String>, needle: List<String>): Boolean =
        needle.isNotEmpty() && needle.all { it in spoken }

    private const val MIN_LABEL = 3

    private val ALIASES = mapOf(
        "chrome" to "com.android.chrome",
        "youtube" to "com.google.android.youtube",
        "youtube music" to "com.google.android.apps.youtube.music",
        "yt music" to "com.google.android.apps.youtube.music",
        "gmail" to "com.google.android.gm",
        "maps" to "com.google.android.apps.maps",
        "photos" to "com.google.android.apps.photos",
        "play store" to "com.android.vending",
        "playstore" to "com.android.vending",
        "messages" to "com.samsung.android.messaging",
        "message" to "com.samsung.android.messaging",
        "sms" to "com.samsung.android.messaging",
        "messenger" to "com.facebook.orca",
        "facebook" to "com.facebook.katana",
        "whatsapp" to "com.whatsapp",
        "viber" to "com.viber.voip",
        "clock" to "com.sec.android.app.clockpackage",
    )
}
