package com.jarvis.assistant.ai

/** Short phrases that mean the user has nothing more to ask. */
internal object EndPhrases {
    fun isEnd(t: String): Boolean {
        val s = t.trim().trimEnd('.', '!', '?', ',')
        if (s in EXACT) return true
        val words = s.split(' ').filter { it.isNotBlank() }
        if (words.size > MAX_WORDS) return false
        return PHRASES.any { it in s }
    }

    private const val MAX_WORDS = 7
    private val EXACT = setOf(
        "no",
        "nope",
        "wala",
        "wala na",
        "hindi na",
        "none",
        "nothing",
        "thanks",
        "thank you",
        "salamat",
        "okay na",
        "ok na",
        "sige na",
        "that's it",
        "thats it",
        "i'm good",
        "im good",
    )
    private val PHRASES = listOf(
        "that's all",
        "that is all",
        "thats all",
        "nothing else",
        "no thanks",
        "no thank you",
        "wala na akong",
        "wala na po",
        "wala nang",
        "okay na ako",
        "salamat jarvis",
        "thank you jarvis",
    )
}
