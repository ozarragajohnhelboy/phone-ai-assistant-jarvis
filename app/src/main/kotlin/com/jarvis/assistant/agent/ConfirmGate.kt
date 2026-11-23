package com.jarvis.assistant.agent

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton

sealed interface PendingConfirm {
    val spoken: String

    data class Sms(val name: String, val number: String, val body: String) : PendingConfirm {
        override val spoken: String = "I'll text $name: $body. Say yes to send, or cancel."
    }

    data class WhatsApp(val name: String, val number: String, val body: String) : PendingConfirm {
        override val spoken: String = "I'll send a WhatsApp to $name: $body. Say yes to send, or cancel."
    }

    data class Call(val name: String, val number: String) : PendingConfirm {
        override val spoken: String = "I'll call $name. Say yes to place the call, or cancel."
    }

    /** A paused on-screen task that continues only after a spoken yes. */
    class Resume(
        override val spoken: String,
        val block: suspend () -> TurnResult,
    ) : PendingConfirm
}

/** Holds one sensitive action until the user confirms it by voice. */
@Singleton
class ConfirmGate @Inject constructor() {
    @Volatile private var pending: PendingConfirm? = null
    @Volatile private var untilElapsed = 0L

    fun offer(action: PendingConfirm) {
        pending = action
        untilElapsed = SystemClock.elapsedRealtime() + TTL_MS
    }

    fun current(): PendingConfirm? {
        val action = pending ?: return null
        if (SystemClock.elapsedRealtime() > untilElapsed) {
            pending = null
            return null
        }
        return action
    }

    fun clear() {
        pending = null
        untilElapsed = 0L
    }

    private companion object {
        const val TTL_MS = 90_000L
    }
}
