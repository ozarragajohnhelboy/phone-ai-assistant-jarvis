package com.jarvis.assistant.ai

/** Short device-control phrases. Longer questions stay with the cloud model. */
internal object DevicePhrases {
    fun parse(t: String): LocalAction? {
        if (t.length > 72) return null
        VolumePhrases.parse(t)?.let { return it }
        parseTorch(t)?.let { return it }
        parseWifi(t)?.let { return it }
        parseBluetooth(t)?.let { return it }
        parseBrightness(t)?.let { return it }
        parseReadScreen(t)?.let { return it }
        parseScroll(t)?.let { return it }
        parseTap(t)?.let { return it }
        return null
    }

    private fun parseTorch(t: String): LocalAction.SetTorch? {
        if (!hasAny(t, TORCH_WORDS)) return null
        val on = when {
            hasAny(t, OFF_WORDS) -> false
            hasAny(t, ON_WORDS) -> true
            t in TORCH_ON_EXACT -> true
            t in TORCH_OFF_EXACT -> false
            else -> return null
        }
        return LocalAction.SetTorch(on)
    }

    private fun parseWifi(t: String): LocalAction.SetWifi? {
        if (!hasAny(t, WIFI_WORDS)) return null
        val on = when {
            t in WIFI_STATUS || t.startsWith("is wifi") || t.startsWith("wifi status") -> null
            hasAny(t, OFF_WORDS) -> false
            hasAny(t, ON_WORDS) -> true
            else -> null
        }
        return LocalAction.SetWifi(on)
    }

    private fun parseBluetooth(t: String): LocalAction.SetBluetooth? {
        if (!t.contains("bluetooth")) return null
        val on = when {
            t.contains("status") || t.startsWith("is bluetooth") -> null
            hasAny(t, OFF_WORDS) -> false
            hasAny(t, ON_WORDS) -> true
            else -> null
        }
        return LocalAction.SetBluetooth(on)
    }

    private fun parseBrightness(t: String): LocalAction.SetBrightness? {
        if (!hasAny(t, BRIGHT_WORDS)) return null
        val move = when {
            hasAny(t, listOf("max", "full", "brightest")) -> BrightnessMove.Max
            hasAny(t, listOf("min", "minimum", "darkest")) -> BrightnessMove.Min
            hasAny(t, listOf("down", "dim", "lower", "hinaan", "dilim")) -> BrightnessMove.Down
            hasAny(t, listOf("up", "brighter", "increase", "lakas", "liwanag")) -> BrightnessMove.Up
            else -> return null
        }
        return LocalAction.SetBrightness(move)
    }

    private fun parseReadScreen(t: String): LocalAction.ReadScreen? {
        if (t in READ_SCREEN) return LocalAction.ReadScreen
        if (t.startsWith("what's on") && t.contains("screen")) return LocalAction.ReadScreen
        if (t.startsWith("what is on") && t.contains("screen")) return LocalAction.ReadScreen
        if (t.contains("naka-display") || t.contains("naka display")) return LocalAction.ReadScreen
        if (t.contains("nasa screen")) return LocalAction.ReadScreen
        return null
    }

    private fun parseScroll(t: String): LocalAction.ScrollScreen? {
        val down = when {
            t in SCROLL_DOWN || t.startsWith("scroll down") || t.startsWith("swipe down") -> true
            t in SCROLL_UP || t.startsWith("scroll up") || t.startsWith("swipe up") -> false
            else -> return null
        }
        return LocalAction.ScrollScreen(down)
    }

    private fun parseTap(t: String): LocalAction.TapLabel? {
        for (prefix in TAP_PREFIX) {
            if (!t.startsWith(prefix)) continue
            val label = t.removePrefix(prefix).trim().removePrefix("the ").trim()
            if (label.length in 1..40) return LocalAction.TapLabel(label)
        }
        return null
    }

    private fun hasAny(t: String, words: List<String>): Boolean = words.any { it in t }

    private val ON_WORDS = listOf("on", "enable", "open", "buksan", "i-on", "ion", "sindi")
    private val OFF_WORDS = listOf("off", "disable", "close", "patay", "i-off", "ioff")
    private val TORCH_WORDS = listOf("flashlight", "flash light", "torch", "flash")
    private val WIFI_WORDS = listOf("wifi", "wi-fi", "wi fi")
    private val BRIGHT_WORDS = listOf("brightness", "brighter", "dim the", "liwanag")
    private val TORCH_ON_EXACT = setOf(
        "flashlight",
        "flashlight on",
        "torch on",
        "turn on flashlight",
        "turn on the flashlight",
        "turn on torch",
        "open flashlight",
        "buksan ang flashlight",
        "buksan mo ang flashlight",
        "sindi flashlight",
    )
    private val TORCH_OFF_EXACT = setOf(
        "flashlight off",
        "torch off",
        "turn off flashlight",
        "turn off the flashlight",
        "turn off torch",
        "patayin ang flashlight",
        "patay flashlight",
    )
    private val WIFI_STATUS = setOf("wifi status", "wi-fi status", "is wifi on", "is wi-fi on")
    private val READ_SCREEN = setOf(
        "what's on the screen",
        "whats on the screen",
        "what is on the screen",
        "read the screen",
        "read the display",
        "what's on display",
        "whats on display",
        "ano ang naka-display",
        "ano ang naka display",
        "ano ang nasa screen",
        "anong nasa screen",
    )
    private val SCROLL_DOWN = setOf("scroll down", "swipe down", "ibaba", "scroll pababa")
    private val SCROLL_UP = setOf("scroll up", "swipe up", "itaas", "scroll pataas")
    private val TAP_PREFIX = listOf("tap ", "press ", "click ", "pindutin ang ", "pindutin ", "i-tap ang ", "i-tap ")
}
