package com.jarvis.assistant.access

/** Labels and view ids that close an ad, interstitial, or popup. */
internal object DismissLabels {
    fun matches(label: String): Boolean {
        val t = label.lowercase().trim()
        if (t.isEmpty()) return false
        if (t in EXACT) return true
        return CONTAINS.any { it in t }
    }

    fun idLooksLikeDismiss(viewId: String): Boolean {
        val id = viewId.lowercase()
        return ID_HINTS.any { it in id }
    }

    private val EXACT = setOf(
        "close", "close ad", "close ads", "skip", "skip ad", "skip ads", "skip video",
        "skip to video", "not now", "no thanks", "dismiss", "got it", "isara",
        "x", "×", "⨯", "✕",
    )
    private val CONTAINS = listOf(
        "close ad", "skip ad", "skip video", "not now", "no thanks",
    )
    private val ID_HINTS = listOf(
        "close", "skip", "dismiss", "ad_close", "btn_close", "iv_close", "btn_skip",
    )
}
