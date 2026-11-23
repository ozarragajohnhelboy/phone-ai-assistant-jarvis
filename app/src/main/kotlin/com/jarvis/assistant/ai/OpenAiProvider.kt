package com.jarvis.assistant.ai

import com.jarvis.assistant.vault.SecretStore
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

@Singleton
class OpenAiProvider @Inject constructor(
    private val http: OkHttpClient,
    private val secrets: SecretStore,
) : AiProvider {

    override suspend fun transcribe(wav: ByteArray): String {
        return try {
            transcribeWith(TRANSCRIBE_MODEL, wav)
        } catch (e: AiException.Http) {
            if (e.code == 400 || e.code == 404) transcribeWith(TRANSCRIBE_FALLBACK, wav) else throw e
        }
    }

    private suspend fun transcribeWith(model: String, wav: ByteArray): String {
        val key = requireKey()
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model", model)
            .addFormDataPart("prompt", "Filipino and English speech. Personal assistant command.")
            .addFormDataPart(
                "file",
                "command.wav",
                wav.toRequestBody("audio/wav".toMediaType()),
            )
            .build()
        val json = execute(url = "$BASE/audio/transcriptions", key = key, body = body)
        return json.optString("text").trim()
    }

    override suspend fun reply(userText: String, history: List<ChatTurn>): String {
        val key = requireKey()
        val messages = JSONArray().put(
            JSONObject()
                .put("role", "system")
                .put("content", SYSTEM_PROMPT),
        )
        history.forEach { turn ->
            messages.put(JSONObject().put("role", "user").put("content", turn.user))
            messages.put(JSONObject().put("role", "assistant").put("content", turn.assistant))
        }
        messages.put(JSONObject().put("role", "user").put("content", userText))
        val payload = JSONObject()
            .put("model", CHAT_MODEL)
            .put("temperature", 0.5)
            .put("max_tokens", 140)
            .put("messages", messages)
        val json = execute(
            url = "$BASE/chat/completions",
            key = key,
            body = payload.toString().toRequestBody(JSON),
        )
        return json.getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .optString("content")
            .trim()
            .ifBlank { "I have nothing to add." }
    }

    override suspend fun completeJson(system: String, user: String): String {
        return try {
            completeJsonWith(PLANNER_MODEL, system, user)
        } catch (e: AiException.Http) {
            if (e.code == 400 || e.code == 404) completeJsonWith(CHAT_MODEL, system, user) else throw e
        }
    }

    private suspend fun completeJsonWith(model: String, system: String, user: String): String {
        val key = requireKey()
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", user))
        val payload = JSONObject()
            .put("model", model)
            .put("temperature", 0.1)
            .put("max_tokens", 220)
            .put("response_format", JSONObject().put("type", "json_object"))
            .put("messages", messages)
        val json = execute(
            url = "$BASE/chat/completions",
            key = key,
            body = payload.toString().toRequestBody(JSON),
        )
        return json.getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .optString("content")
            .trim()
    }

    override suspend fun warmUp() {
        withContext(Dispatchers.IO) {
            runCatching {
                http.newCall(Request.Builder().url("$BASE/models").head().build()).execute().close()
            }
        }
    }

    private fun requireKey(): String =
        secrets.openAiKey() ?: throw AiException.MissingKey

    private suspend fun execute(url: String, key: String, body: okhttp3.RequestBody): JSONObject =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $key")
                .post(body)
                .build()
            repeat(2) { attempt ->
                val response = try {
                    http.newCall(request).execute()
                } catch (_: IOException) {
                    if (attempt == 0) delay(500)
                    return@repeat
                }
                response.use { res ->
                    val raw = res.body?.string().orEmpty()
                    if (res.code == 401 || res.code == 403) throw AiException.RejectedKey
                    if (!res.isSuccessful) throw AiException.Http(res.code)
                    return@withContext JSONObject(raw)
                }
            }
            throw AiException.Network
        }

    private companion object {
        const val BASE = "https://api.openai.com/v1"
        const val TRANSCRIBE_MODEL = "gpt-4o-mini-transcribe"
        const val TRANSCRIBE_FALLBACK = "whisper-1"
        const val CHAT_MODEL = "gpt-4o-mini"

        /** Multi-step screen planning needs a stronger model than quick chat answers. */
        const val PLANNER_MODEL = "gpt-4.1"
        val JSON = "application/json; charset=utf-8".toMediaType()
        const val SYSTEM_PROMPT =
            "You are Jarvis, a concise personal assistant on the user's Android phone. " +
                "Reply in the same language the user used (English, Filipino, or mixed). " +
                "The reply will be spoken aloud: no markdown, no bullet asterisks, no emoji. " +
                "Keep answers under forty words unless asked for detail. " +
                "Volume, flashlight, brightness, Wi-Fi, Bluetooth, closing apps, dismissing ads, texts and calls are handled on the phone, not by you. " +
                "If the user wants something DONE inside an app (message someone on Messenger, post or like on " +
                "Facebook, search for a person, change an app setting, scroll a feed), reply with exactly one line: " +
                "TASK: <the goal restated in plain English>. Never use TASK for plain questions. " +
                "You cannot unlock a PIN, pattern, or password."
    }
}

sealed class AiException(message: String) : Exception(message) {
    data object MissingKey : AiException("missing key")
    data object Network : AiException("network")
    data object RejectedKey : AiException("rejected key")
    data class Http(val code: Int) : AiException("http $code")
}
