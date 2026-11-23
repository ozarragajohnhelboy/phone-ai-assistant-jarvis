package com.jarvis.assistant.ai

/** Volume phrasing in English and Filipino, including "set volume to 40 percent". */
internal object VolumePhrases {
    private val PERCENT = Regex("""(\d{1,3})\s*(%|percent|porsyento|persyento)?""")

    fun parse(t: String): LocalAction.SetVolume? {
        val mentionsVolume = VOLUME_WORDS.any { it in t }
        val ring = RING_WORDS.any { it in t }
        if (!mentionsVolume && !isBareVolumeCommand(t)) return null

        if (t.startsWith("unmute") || "unmute" in t) return LocalAction.SetVolume(VolumeMove.Unmute, ring = ring)
        if (t.startsWith("mute") || t in MUTE_EXACT || ("mute" in t && "volume" in t)) {
            return LocalAction.SetVolume(VolumeMove.Mute, ring = ring)
        }

        percentOf(t)?.let { return LocalAction.SetVolume(VolumeMove.Set, it, ring) }

        val move = when {
            MAX_WORDS.any { it in t } -> VolumeMove.Max
            MIN_WORDS.any { it in t } -> VolumeMove.Min
            DOWN_WORDS.any { it in t } -> VolumeMove.Down
            UP_WORDS.any { it in t } -> VolumeMove.Up
            else -> return null
        }
        return LocalAction.SetVolume(move, ring = ring)
    }

    private fun isBareVolumeCommand(t: String): Boolean =
        t in BARE_UP || t in BARE_DOWN || t in MUTE_EXACT

    private fun percentOf(t: String): Int? {
        if ("volume" !in t && "lakas" !in t) return null
        val match = PERCENT.find(t) ?: return null
        val value = match.groupValues[1].toIntOrNull() ?: return null
        val hasUnit = match.groupValues[2].isNotEmpty() || "to " in t || " sa " in t
        if (!hasUnit && value > 15) return null
        return value.coerceIn(0, 100)
    }

    private val VOLUME_WORDS = listOf("volume", "sound level", "lakas ng", "tunog")
    private val RING_WORDS = listOf("ringtone", "ringer", "ring volume", "ring tone")
    private val UP_WORDS = listOf(
        "up", "increase", "raise", "louder", "higher", "more", "taas", "lakasan", "palakasin", "lakas",
    )
    private val DOWN_WORDS = listOf(
        "down", "decrease", "lower", "quieter", "softer", "less", "baba", "hina",
    )
    private val MAX_WORDS = listOf("max", "maximum", "full", "pinakamalakas", "highest")
    private val MIN_WORDS = listOf("minimum", "lowest", "pinakamahina")
    private val BARE_UP = setOf("louder", "lakasan", "lakasan mo", "palakasin mo", "turn it up", "make it louder")
    private val BARE_DOWN = setOf("quieter", "hinaan", "hinaan mo", "hinaan mo ng konti", "turn it down", "make it quieter")
    private val MUTE_EXACT = setOf("mute", "i-mute", "imute", "silence")
}
