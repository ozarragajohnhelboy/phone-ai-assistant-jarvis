package com.jarvis.assistant.ai

/** Replaceable cloud/on-device brain. Implementations must never log credentials. */
interface AiProvider {
    suspend fun transcribe(wav: ByteArray): String
    suspend fun reply(userText: String, history: List<ChatTurn>): String

    /** One low-temperature call that must return a single JSON object as text. */
    suspend fun completeJson(system: String, user: String): String

    /** Optional: open the connection early so the first real request is faster. */
    suspend fun warmUp() {}
}

data class ChatTurn(val user: String, val assistant: String)
