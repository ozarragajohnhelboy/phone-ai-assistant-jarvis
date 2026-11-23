package com.jarvis.assistant.ai

/** Call and message phrasing. Send never happens here; confirmation is separate. */
internal object CommsPhrases {
    fun parse(t: String): LocalAction? {
        if (t.length > 160) return null
        parseCall(t)?.let { return it }
        parseWhatsApp(t)?.let { return it }
        parseSms(t)?.let { return it }
        return null
    }

    fun isAffirm(t: String): Boolean {
        val s = t.trim().trimEnd('.', '!', '?')
        return s in AFFIRM || AFFIRM_PREFIX.any { s.startsWith(it) }
    }

    fun isDeny(t: String): Boolean {
        val s = t.trim().trimEnd('.', '!', '?')
        return s in DENY || DENY_PREFIX.any { s.startsWith(it) }
    }

    private fun parseCall(t: String): LocalAction.DraftCall? {
        for (prefix in CALL_PREFIX) {
            if (!t.startsWith(prefix)) continue
            val who = t.removePrefix(prefix).trim().removePrefix("si ").trim()
            if (who.length in 2..40 && ' ' !in who.take(1)) return LocalAction.DraftCall(who)
            if (who.length in 2..40) return LocalAction.DraftCall(who)
        }
        return null
    }

    private fun parseWhatsApp(t: String): LocalAction.DraftWhatsApp? {
        if (!t.contains("whatsapp") && !t.contains("whats app")) return null
        val rest = stripChannel(t, WHATSAPP_PREFIX) ?: return null
        val split = splitWhoBody(rest) ?: return null
        return LocalAction.DraftWhatsApp(split.first, split.second)
    }

    private fun parseSms(t: String): LocalAction.DraftSms? {
        if (t.contains("whatsapp") || t.contains("whats app")) return null
        val rest = stripChannel(t, SMS_PREFIX) ?: return null
        val split = splitWhoBody(rest) ?: return null
        return LocalAction.DraftSms(split.first, split.second)
    }

    private fun stripChannel(t: String, prefixes: List<String>): String? {
        for (prefix in prefixes) {
            if (t.startsWith(prefix)) return t.removePrefix(prefix).trim().removePrefix("si ").trim()
        }
        return null
    }

    private fun splitWhoBody(rest: String): Pair<String, String>? {
        for (sep in WHO_BODY_SEP) {
            val at = rest.indexOf(sep)
            if (at <= 0) continue
            val who = rest.substring(0, at).trim().removePrefix("si ").trim()
            val body = rest.substring(at + sep.length).trim()
            if (who.length in 2..40 && body.isNotBlank()) return who to body
        }
        val parts = rest.split(' ', limit = 2)
        if (parts.size == 2 && parts[0].length in 2..40 && parts[1].isNotBlank()) {
            return parts[0] to parts[1]
        }
        return null
    }

    private val CALL_PREFIX = listOf(
        "call ",
        "phone ",
        "dial ",
        "tawagan si ",
        "tawagan mo si ",
        "tawagan kay ",
        "tawag kay ",
        "tawagan ",
    )
    private val SMS_PREFIX = listOf(
        "send a message to ",
        "send an sms to ",
        "send a text to ",
        "send message to ",
        "textahan si ",
        "messagehan si ",
        "text si ",
        "message si ",
        "text ",
        "message ",
        "sms ",
    )
    private val WHATSAPP_PREFIX = listOf(
        "send a whatsapp to ",
        "send whatsapp to ",
        "whatsapp si ",
        "whatsapp ",
        "message on whatsapp ",
    )
    private val WHO_BODY_SEP = listOf(" saying ", " that ", " na ", ": ", " and say ")
    private val AFFIRM = setOf(
        "yes",
        "yeah",
        "yep",
        "yup",
        "ok",
        "okay",
        "sure",
        "confirm",
        "do it",
        "send it",
        "send",
        "go",
        "go ahead",
        "sige",
        "oo",
        "oo sige",
        "sige send",
        "meron",
        "mayroon",
        "meron pa",
        "mayroon pa",
        "may iba pa",
        "yes please",
    )
    private val AFFIRM_PREFIX = listOf("yes ", "okay ", "ok ", "sige ", "oo ", "meron ", "mayroon ")
    private val DENY = setOf("no", "nope", "don't", "dont", "stop", "huwag", "wag", "wala", "wala na", "hindi na")
    private val DENY_PREFIX = listOf("no ", "don't ", "do not ", "huwag ", "wag ", "wala ")
}
