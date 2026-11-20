package com.jarvis.assistant.ai

class LocalCommands {
    fun interpret(transcript: String): LocalAction? {
        val t = transcript.lowercase().trim().trimEnd('.', '!', '?')
        if (t.isEmpty()) return LocalAction.Unheard
        val stop = listOf(
            "stop listening",
            "go to sleep",
            "sleep",
            "tumigil",
            "tulog ka",
            "stop na",
        )
        if (stop.any { t == it || t.endsWith(it) || t.contains("stop listening") }) {
            return LocalAction.StopListening
        }
        return null
    }
}

sealed interface LocalAction {
    data object Unheard : LocalAction
    data object StopListening : LocalAction
}
