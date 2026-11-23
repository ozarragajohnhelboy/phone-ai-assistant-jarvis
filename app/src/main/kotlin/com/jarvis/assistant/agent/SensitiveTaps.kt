package com.jarvis.assistant.agent

/** Labels that must never be tapped without a spoken yes, whatever the planner says. */
internal object SensitiveTaps {
    private val PATTERN = Regex(
        """\b(send|post|share|publish|delete|remove|pay|buy|purchase|place order|confirm|submit|unsend|""" +
            """log ?out|sign ?out|unfriend|block|report|call|ipadala|i-post|ibahagi|burahin|bayaran|bilhin|tawag)\b""",
    )

    fun matches(label: String): Boolean = PATTERN.containsMatchIn(label.lowercase())
}
