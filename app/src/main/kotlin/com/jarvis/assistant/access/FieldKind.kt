package com.jarvis.assistant.access

/** Marks search boxes vs chat composers so the agent does not type in the wrong field. */
internal object FieldKind {
    const val SEARCH = "search"
    const val COMPOSE = "compose"

    fun of(label: String, hint: String, viewId: String, band: String, editable: Boolean): String {
        val blob = "$label $hint $viewId".lowercase()
        val looksSearch = SEARCH_HINTS.any { it in blob }
        val looksCompose = COMPOSE_HINTS.any { it in blob }
        if (editable) {
            if (looksSearch) return SEARCH
            if (looksCompose) return COMPOSE
            if (band == "bottom") return COMPOSE
            if (band == "top") return SEARCH
            return ""
        }
        if (looksSearch && band == "top") return SEARCH
        if (looksCompose && band == "bottom") return COMPOSE
        return ""
    }

    fun band(top: Int, screenBottom: Int): String {
        val h = screenBottom.coerceAtLeast(1)
        return when {
            top < h * 0.22f -> "top"
            top > h * 0.70f -> "bottom"
            else -> "mid"
        }
    }

    private val SEARCH_HINTS = listOf(
        "search", "ask meta", "find people", "find friends", "hanap",
    )
    private val COMPOSE_HINTS = listOf(
        "message", "type a message", "write a message", "send a message",
        "composer", "chat box", "aa",
    )
}
