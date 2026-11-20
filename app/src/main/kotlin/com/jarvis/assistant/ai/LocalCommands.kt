package com.jarvis.assistant.ai

/**
 * Commands handled on-device so fillers, cancel, sleep, and clock questions
 * do not pay for a cloud round-trip.
 */
class LocalCommands(
    private val clock: LocalClock = LocalClock(),
) {
    fun interpret(transcript: String): LocalAction? {
        val raw = transcript.lowercase().trim().trimEnd('.', '!', '?')
        if (raw.isEmpty()) return LocalAction.Unheard
        val t = stripWake(raw)

        if (isPinAttempt(t)) return LocalAction.PinRefused
        if (isCancel(t)) return LocalAction.Cancel
        if (isStop(t)) return LocalAction.StopListening
        if (isUnlock(t)) return LocalAction.Unlock
        if (isHome(t)) return LocalAction.GoHome
        if (isBack(t)) return LocalAction.GoBack
        extractOpen(t)?.let { return LocalAction.OpenApp(it) }
        if (isTime(t)) return LocalAction.Speak(clock.spokenTime(filipino = looksFilipino(t)))
        if (isDate(t)) return LocalAction.Speak(clock.spokenDate(filipino = looksFilipino(t)))
        return null
    }

    private fun stripWake(text: String): String {
        var t = text
        for (prefix in WAKE_PREFIXES) {
            if (t.startsWith(prefix)) {
                t = t.removePrefix(prefix).trim().trimStart(',', '-').trim()
                break
            }
        }
        return t
    }

    private fun isStop(t: String): Boolean {
        if (t in STOP_EXACT || STOP_PREFIX.any { t.startsWith(it) }) return true
        val words = t.split(' ').filter { it.isNotBlank() }
        if (words.size <= SLEEP_MAX_WORDS && words.any { it == "sleep" }) return true
        return words.size <= SLEEP_MAX_WORDS + 1 && STOP_PHRASES.any { it in t }
    }

    private fun isCancel(t: String): Boolean =
        t in CANCEL_EXACT || CANCEL_PREFIX.any { t.startsWith(it) }

    private fun isTime(t: String): Boolean {
        if (t in TIME_EXACT) return true
        if (t.length < 42 && "what time" in t) return true
        if ("anong oras" in t || "ano ang oras" in t) return true
        return false
    }

    private fun isDate(t: String): Boolean {
        if (t in DATE_EXACT) return true
        if (t.length < 42 && ("what date" in t || "what's the date" in t || "what day" in t)) return true
        if ("anong petsa" in t || "ano ang petsa" in t || "anong araw" in t) return true
        return false
    }

    private fun isUnlock(t: String): Boolean =
        t in UNLOCK_EXACT || t.startsWith("unlock the phone") || t.startsWith("buksan ang phone")

    private fun isHome(t: String): Boolean =
        t in HOME_EXACT

    private fun isBack(t: String): Boolean =
        t in BACK_EXACT

    private fun isPinAttempt(t: String): Boolean {
        val compact = t.replace(" ", "")
        if (compact.all { it.isDigit() } && compact.length in 4..8) return true
        val digits = t.filter { it.isDigit() }
        if (digits.length in 4..8 && PIN_HINT.any { it in t }) return true
        return false
    }

    private fun extractOpen(t: String): String? {
        for (prefix in OPEN_PREFIX) {
            val at = t.indexOf(prefix)
            if (at < 0) continue
            var rest = t.substring(at + prefix.length).trim()
            rest = rest.removePrefix("the ").removePrefix("ang ").removePrefix("mo ang ").trim()
            rest = rest.split(" for me", " nga", " please", " paki").first().trim()
            if (rest.isNotBlank() && rest.length in 2..40) return rest
        }
        return null
    }

    private fun looksFilipino(t: String): Boolean =
        listOf("anong", "ano ang", "oras", "petsa", "araw", "ngayon").any { it in t } &&
            !t.startsWith("what")

    private companion object {
        val WAKE_PREFIXES = listOf("hey jarvis", "hi jarvis", "jarvis")
        val STOP_EXACT = setOf(
            "stop listening",
            "go to sleep",
            "sleep",
            "tumigil",
            "tulog ka",
            "tulog ka na",
            "stop na",
        )
        val STOP_PREFIX = listOf("stop listening", "go to sleep")
        val STOP_PHRASES = listOf("stop listening", "go quiet", "tulog ka", "matulog ka", "tumigil ka")
        const val SLEEP_MAX_WORDS = 5
        val CANCEL_EXACT = setOf(
            "cancel",
            "never mind",
            "nevermind",
            "forget it",
            "huwag na",
            "wag na",
            "kanselahin",
            "kansela",
        )
        val CANCEL_PREFIX = listOf("cancel ", "never mind ", "kanselahin ")
        val TIME_EXACT = setOf(
            "what time is it",
            "what's the time",
            "whats the time",
            "what time",
            "tell me the time",
            "anong oras",
            "anong oras na",
            "ano ang oras",
        )
        val UNLOCK_EXACT = setOf(
            "unlock",
            "unlock phone",
            "unlock the phone",
            "open the phone",
            "wake the screen",
            "buksan ang phone",
            "buksan mo ang phone",
        )
        val HOME_EXACT = setOf("go home", "home screen", "umuwi")
        val BACK_EXACT = setOf("go back", "back", "balik")
        val PIN_HINT = listOf("pin", "password", "passcode", "unlock")
        val OPEN_PREFIX = listOf(
            "open ",
            "launch ",
            "start ",
            "buksan ang ",
            "buksan mo ang ",
            "buksan ",
        )
        val DATE_EXACT = setOf(
            "what's the date",
            "whats the date",
            "what is the date",
            "what day is it",
            "what's the day",
            "anong petsa",
            "anong petsa na",
            "ano ang petsa",
            "anong araw",
            "anong araw ngayon",
        )
    }
}

sealed interface LocalAction {
    data object Unheard : LocalAction
    data object StopListening : LocalAction
    data object Cancel : LocalAction
    data object Unlock : LocalAction
    data object GoHome : LocalAction
    data object GoBack : LocalAction
    data object PinRefused : LocalAction
    data class OpenApp(val name: String) : LocalAction
    data class Speak(val spoken: String) : LocalAction
}
