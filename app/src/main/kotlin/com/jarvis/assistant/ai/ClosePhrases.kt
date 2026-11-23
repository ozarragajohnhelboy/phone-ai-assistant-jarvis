package com.jarvis.assistant.ai

/** Close an app, stop playback, or dismiss a popup that sits above the app. */
internal object ClosePhrases {
    fun parse(t: String): LocalAction? {
        if (t.length > 72) return null
        if (UiTaskPhrases.CONNECTORS.any { it in " $t " }) return null
        if (isAd(t)) return LocalAction.DismissAd
        if (isPauseOnly(t)) return LocalAction.PausePlayback
        if (t in CLOSE_EXACT) return LocalAction.CloseApp(null)
        return parseCloseApp(t)
    }

    private fun isAd(t: String): Boolean {
        if (t in AD_EXACT) return true
        return AD_HINTS.any { it in t } && CLOSE_HINTS.any { it in t }
    }

    private fun isPauseOnly(t: String): Boolean {
        if (t in PAUSE_EXACT) return true
        if (CLOSE_APP_PREFIX.any { t.startsWith(it) }) return false
        return PAUSE_HINTS.any { it in t } && MEDIA_HINTS.any { it in t }
    }

    private fun parseCloseApp(t: String): LocalAction.CloseApp? {
        val prefix = CLOSE_APP_PREFIX.firstOrNull { t.startsWith(it) } ?: return null
        var rest = t.removePrefix(prefix).trim()
            .removePrefix("the ").removePrefix("ang ").removePrefix("yung ").trim()
        rest = rest.removeSuffix(" app").removeSuffix(" application").trim()
        if (rest.isEmpty() || rest in THIS_APP) return LocalAction.CloseApp(null)
        if (DEVICE_WORDS.any { it in rest }) return null
        if (rest in AD_NOUNS) return null
        if (rest.length in 2..40) return LocalAction.CloseApp(rest)
        return null
    }

    private val AD_EXACT = setOf(
        "close the ad", "close ad", "close ads", "close the ads", "skip the ad", "skip ad",
        "dismiss the ad", "dismiss popup", "dismiss the popup", "close popup", "close the popup",
        "close pop up", "close the pop up", "isara ang ad", "isara ang ads", "isara yung ad",
        "isara mo yung ad", "isara mo yung ads", "isara ang popup", "isara ang pop up",
        "isara yung popup", "close the popup ad",
    )
    private val AD_HINTS = listOf(" ad", "ads", "popup", "pop up", "pop-up", "interstitial")
    private val CLOSE_HINTS = listOf("close", "isara", "skip", "dismiss", "i-close", "iclose")
    private val PAUSE_EXACT = setOf(
        "pause", "pause music", "pause the music", "stop the music", "stop music",
        "pause the song", "stop the song", "tumigil ang music", "tumigil ang kanta",
        "pause video", "pause the video",
    )
    private val PAUSE_HINTS = listOf("pause", "stop the music", "stop music")
    private val MEDIA_HINTS = listOf("music", "song", "kanta", "video")
    private val CLOSE_EXACT = setOf(
        "close", "close it", "close this", "close app", "close the app",
        "isara", "isara mo", "isara mo nga", "isara ito",
    )
    private val CLOSE_APP_PREFIX = listOf(
        "force close ", "force-close ", "close the ", "close ", "exit ", "quit ",
        "isara mo ang ", "isara mo yung ", "isara ang ", "isara yung ", "isara mo ",
        "isara ", "i-close ang ", "iclose ang ", "i-close ", "iclose ",
    )
    private val THIS_APP = setOf("app", "this", "this app", "ito", "to", "nito")
    private val DEVICE_WORDS = listOf(
        "wifi", "wi-fi", "bluetooth", "flashlight", "torch", "flash", "volume", "brightness",
    )
    private val AD_NOUNS = setOf("ad", "ads", "popup", "pop up", "pop-up")
}
