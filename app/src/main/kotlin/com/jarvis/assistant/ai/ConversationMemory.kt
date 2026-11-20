package com.jarvis.assistant.ai

import java.util.ArrayDeque
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConversationMemory @Inject constructor() {
    private val turns = ArrayDeque<ChatTurn>()

    @Synchronized
    fun history(): List<ChatTurn> = turns.toList()

    @Synchronized
    fun add(user: String, assistant: String) {
        turns.addLast(ChatTurn(user, assistant))
        while (turns.size > MAX_TURNS) turns.removeFirst()
    }

    @Synchronized
    fun clear() = turns.clear()

    private companion object {
        const val MAX_TURNS = 6
    }
}
