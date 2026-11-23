package com.jarvis.assistant.agent

import com.jarvis.assistant.access.FieldKind
import com.jarvis.assistant.access.ScreenSnapshot
import com.jarvis.assistant.access.UiNode
import java.text.Normalizer

/**
 * Deterministic Messenger steps: find the person by name, then type only in
 * the compose box at the bottom. The cloud planner is a fallback, not the
 * first guess for "who" and "where do I type".
 */
internal object ChatGuide {
    fun next(
        goal: String,
        screen: ScreenSnapshot,
        history: List<String>,
        lastTyped: String,
    ): UiDecision? {
        val target = parse(goal, screen.packageName) ?: return null
        val who = target.who
        val inApp = screen.packageName == MESSENGER_PKG
        if (!inApp) return UiDecision.OpenApp("Messenger")

        if (isProfileOrSettings(screen)) return UiDecision.Back

        val composers = screen.nodes.filter { it.kind == FieldKind.COMPOSE }
        val compose = composers.firstOrNull { it.editable && !it.draft }
            ?: composers.firstOrNull { !it.draft }
        val search = screen.nodes.firstOrNull { it.kind == FieldKind.SEARCH && it.editable }
            ?: screen.nodes.firstOrNull { it.kind == FieldKind.SEARCH && it.band == "top" }
        val inThread = composers.isNotEmpty() || looksLikeThread(screen, who)
        val threadMatches = inThread && screen.nodes.any { nameMatches(it.label, who) }
        val tappedIn = history.any { it.startsWith("tap [") && it.endsWith("ok") }

        if (inThread && !threadMatches && fold(lastTyped) != fold(who) && !tappedIn) {
            return UiDecision.Back
        }
        if (inThread && target.body.isNullOrBlank()) {
            return UiDecision.Done("Opened $who's chat.")
        }
        if (inThread && target.body != null && compose == null) {
            return UiDecision.Fail("That chat already has a draft. I won't overwrite it.")
        }
        if (inThread && target.body != null && compose != null) {
            if (fold(lastTyped) == fold(target.body)) {
                val send = screen.nodes.firstOrNull { it.clickable && SEND.any { key -> key == it.label.lowercase() } }
                    ?: return UiDecision.Done("Typed the message. Say send if you want it sent.")
                return UiDecision.Tap(send.index, sensitive = true, say = "Send this to $who.")
            }
            if (compose.focused || history.any { it.contains("tap [${compose.index}]") && it.endsWith("ok") }) {
                return UiDecision.Type(compose.index, target.body, submit = false)
            }
            return UiDecision.Tap(compose.index, sensitive = false, say = "")
        }

        if (history.size == 1 && history[0].startsWith("open")) return UiDecision.Wait

        val row = bestNameRow(screen, who)
        if (row != null) return UiDecision.Tap(row.index, sensitive = false, say = "")

        val typedName = fold(lastTyped) == fold(who)
        if (typedName) {
            val result = bestNameRow(screen, who)
            if (result != null) return UiDecision.Tap(result.index, sensitive = false, say = "")
            val typedAt = history.indexOfLast { it.startsWith("type into") }
            val waitsAfterType = if (typedAt < 0) 0 else history.drop(typedAt).count { it == "wait" }
            if (waitsAfterType < 4) return UiDecision.Wait
            return UiDecision.Fail("I couldn't find $who in Messenger search.")
        }

        if (history.count { it == "wait" } < 2) return UiDecision.Wait

        if (search == null) return UiDecision.Fail("I can't find Messenger search on this screen.")
        if (search.editable && (search.focused || history.any { it.contains("tap [${search.index}]") })) {
            return UiDecision.Type(search.index, who, submit = false)
        }
        return UiDecision.Tap(search.index, sensitive = false, say = "")
    }

    private fun bestNameRow(screen: ScreenSnapshot, who: String): UiNode? =
        screen.nodes
            .filter { !it.editable && it.band != "top" && it.label.length <= 60 }
            .filter { SKIP_ROW.none { skip -> skip in it.label.lowercase() } }
            .map { it to nameScore(it.label, who) }
            .filter { it.second >= MIN_NAME_SCORE }
            .maxByOrNull { (it.second * 100) - it.first.label.length }
            ?.first

    /** The person's name in the top bar means that chat is already open. */
    private fun looksLikeThread(screen: ScreenSnapshot, who: String): Boolean =
        screen.nodes.take(12).any { it.band == "top" && nameMatches(it.label, who) }

    private fun isProfileOrSettings(screen: ScreenSnapshot): Boolean {
        val labels = screen.nodes.map { it.label.lowercase() }
        return SETTINGS_MARKERS.count { marker -> labels.any { marker in it } } >= 2
    }

    private fun nameMatches(label: String, who: String): Boolean = nameScore(label, who) >= MIN_NAME_SCORE

    private fun nameScore(label: String, who: String): Int {
        val a = fold(label).split(' ').filter { it.length > 1 }
        val b = fold(who).split(' ').filter { it.length > 1 }
        if (a.isEmpty() || b.isEmpty()) return 0
        if (a == b) return 100
        val overlap = b.count { token -> token in a }
        if (overlap == 0) return 0
        if (b.size == 1 && a.size == 1) return 100
        if (overlap == b.size) return 90 - (a.size - overlap).coerceAtLeast(0)
        if (b.size >= 2 && overlap >= 2) return 70 + overlap
        if (b.size == 1 && a.first() == b.first()) return 60
        return 0
    }

    private fun fold(value: String): String {
        val nfd = Normalizer.normalize(value, Normalizer.Form.NFD)
        return nfd.replace(MARKS, "")
            .lowercase()
            .replace(NON_ALNUM, " ")
            .trim()
    }

    private fun parse(goal: String, packageName: String): Target? {
        var t = goal.lowercase().trim().trimEnd('.', '!', '?')
        val messenger = "messenger" in t || packageName == MESSENGER_PKG
        if (!messenger) return null
        STRIP.forEach { t = t.replace(it, " ") }
        t = t.replace(Regex("\\s+"), " ").trim()
        for (prefix in FIND_PREFIX) {
            if (!t.startsWith(prefix)) continue
            val who = t.removePrefix(prefix).trim().removePrefix("si ").trim()
            if (who.length in 2..60) return Target(who, body = null)
        }
        for (prefix in CHAT_PREFIX) {
            if (!t.startsWith(prefix)) continue
            val rest = t.removePrefix(prefix).trim().removePrefix("si ").trim()
            val split = splitWhoBody(rest)
            if (split != null) return Target(split.first, split.second)
            if (rest.length in 2..60) return Target(rest, body = null)
        }
        return null
    }

    private fun splitWhoBody(rest: String): Pair<String, String>? {
        for (sep in BODY_SEP) {
            val at = rest.indexOf(sep)
            if (at <= 0) continue
            val who = rest.substring(0, at).trim()
            val body = rest.substring(at + sep.length).trim()
            if (who.length in 2..60 && body.isNotBlank()) return who to body
        }
        return null
    }

    private data class Target(val who: String, val body: String?)

    private const val MESSENGER_PKG = "com.facebook.orca"
    private const val MIN_NAME_SCORE = 55
    private val MARKS = Regex("\\p{M}+")
    private val NON_ALNUM = Regex("[^a-z0-9]+")
    private val SEND = setOf("send", "send message")
    private val SETTINGS_MARKERS = listOf(
        "chat info", "pinned messages", "nicknames", "turn on active status",
        "view all media", "mute ", "customise", "customize", "theme",
    )
    private val SKIP_ROW = listOf(
        "active now", "you:", "meta ai", "marketplace", "stories", "chats", "calls",
        "profile", "nicknames", "search", "customise", "customize",
        "see more", "more people", "ask",
    )
    private val STRIP = listOf(
        "in messenger", "on messenger", "sa messenger", "open messenger and",
        "open messenger", "messenger",
    )
    private val FIND_PREFIX = listOf(
        "find ", "search for ", "search ", "hanapin mo si ", "hanapin si ", "hanapin ",
        "hanap si ", "hanap ", "look for ",
    )
    private val CHAT_PREFIX = listOf(
        "message si ", "message ", "chat with ", "chat si ", "chat ",
        "i-chat si ", "ichat si ", "i-chat ", "ichat ",
        "open the chat of ", "open chat with ",
    )
    private val BODY_SEP = listOf(" saying ", " that ", " na ", ": ")
}
