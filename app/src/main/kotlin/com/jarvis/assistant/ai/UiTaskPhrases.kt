package com.jarvis.assistant.ai

/**
 * Spots requests that need several taps inside an app. A plain "open facebook"
 * is not one: that stays a simple app launch.
 */
internal object UiTaskPhrases {
    fun mentionsOtherApp(t: String): Boolean = APP_WORDS.any { it in t }

    fun parse(t: String): LocalAction.UiTask? {
        if (t.length < 8) return null
        if (QUESTION_START.any { t.startsWith(it) }) return null
        if (!mentionsOtherApp(t)) return null
        val hasVerb = VERBS.any { Regex("""\b${Regex.escape(it)}""").containsMatchIn(t) }
        val hasConnector = CONNECTORS.any { it in t }
        if (!hasVerb && !hasConnector) return null
        return LocalAction.UiTask(t)
    }

    private val APP_WORDS = listOf(
        "messenger", "facebook", " fb ", "fb ", "instagram", "tiktok", "youtube", "telegram", "viber",
        "twitter", "shopee", "lazada", "gmail",
    )
    private val VERBS = listOf(
        "post", "like", "react", "comment", "search", "find", "look for", "message", "chat", "send",
        "scroll", "share", "check", "hanapin", "hanap", "i-chat", "ichat", "mag-post", "magpost",
        "i-post", "ipost", "i-like", "ilike", "puntahan", "pumunta", "go to", "change", "tingnan",
        "basahin", "read", "reply", "sagutin", "follow", "unfollow", "subscribe", "call", "tawagan",
    )
    val CONNECTORS = listOf(" and ", " then ", " tapos ", " saka ", " at pagkatapos ")
    private val QUESTION_START = listOf(
        "what is", "what's", "who is", "who's", "how do", "how does", "why ", "when ", "where is",
        "ano ang", "sino si", "bakit ",
    )
}
