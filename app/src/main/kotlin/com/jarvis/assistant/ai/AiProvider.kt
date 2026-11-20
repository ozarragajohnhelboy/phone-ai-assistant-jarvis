package com.jarvis.assistant.ai

/** Replaceable cloud/on-device brain. Implementations must never log credentials. */
interface AiProvider {
    suspend fun transcribe(wav: ByteArray): String
    suspend fun reply(userText: String, history: List<ChatTurn>): String
}

data class ChatTurn(val user: String, val assistant: String)
