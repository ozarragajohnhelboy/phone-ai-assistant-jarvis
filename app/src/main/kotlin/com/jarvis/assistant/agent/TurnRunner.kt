package com.jarvis.assistant.agent

import android.os.SystemClock
import com.jarvis.assistant.ai.AiException
import com.jarvis.assistant.ai.AiProvider
import com.jarvis.assistant.ai.CommsPhrases
import com.jarvis.assistant.ai.ConversationMemory
import com.jarvis.assistant.ai.LocalAction
import com.jarvis.assistant.ai.LocalCommands
import com.jarvis.assistant.audio.WavEncoder
import com.jarvis.assistant.core.AssistantState
import com.jarvis.assistant.core.JarvisStatus
import com.jarvis.assistant.voice.TtsSpeaker
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TurnRunner @Inject constructor(
    private val ai: AiProvider,
    private val memory: ConversationMemory,
    private val tts: TtsSpeaker,
    private val status: JarvisStatus,
    private val devices: DeviceActor,
    private val confirm: ConfirmGate,
) {
    private val local = LocalCommands()

    /** True while a message, call, or screen step waits for the user's yes. */
    fun awaitingConfirm(): Boolean = confirm.current() != null

    suspend fun run(
        samples: FloatArray,
        sampleRate: Int,
        heardSpeech: Boolean,
        mode: TurnMode = TurnMode.Command,
    ): TurnResult {
        if (!heardSpeech || samples.size < sampleRate / 4) {
            status.log("No speech after wake")
            return notUnderstood(mode)
        }
        status.setState(AssistantState.PROCESSING)
        status.log("Transcribing command")
        val wav = WavEncoder.fromMonoPcm(samples, sampleRate)
        val transcribeStarted = SystemClock.elapsedRealtime()
        val transcript = try {
            ai.transcribe(wav)
        } catch (e: AiException) {
            speakError(e)
            return TurnResult.ContinueListening
        } catch (e: Exception) {
            status.log("Transcribe failed: ${e.javaClass.simpleName}")
            tts.speakAndWait("Something went wrong.")
            return TurnResult.ContinueListening
        }
        if (transcript.isBlank() || looksLikePromptEcho(transcript)) return notUnderstood(mode)
        status.log("Transcribed in ${SystemClock.elapsedRealtime() - transcribeStarted} ms")
        return handleTranscript(transcript, mode)
    }

    /** Opens the network connection while the user is still speaking. Sends no audio. */
    suspend fun prewarm() = ai.warmUp()

    /** Entry point once speech is already text; also used by the debug command hook. */
    suspend fun handleTranscript(transcript: String, mode: TurnMode = TurnMode.Command): TurnResult {
        status.setLastHeard(transcript)
        status.log("Heard: $transcript")
        val spoken = normalizeConfirm(transcript)

        confirm.current()?.let { pending ->
            when {
                CommsPhrases.isAffirm(spoken) -> {
                    confirm.clear()
                    status.log("Action confirmed")
                    return devices.executeConfirmed(pending)
                }
                CommsPhrases.isDeny(spoken) -> {
                    confirm.clear()
                    status.log("Action declined")
                    tts.speakAndWait("Cancelled.")
                    return TurnResult.ContinueListening
                }
                else -> confirm.clear()
            }
        }

        val action = local.interpret(transcript)
        if (mode == TurnMode.AnswerMore && action != LocalAction.EndSession &&
            CommsPhrases.isAffirm(spoken)
        ) {
            tts.speakAndWait("Just call my name if you want something.")
            return TurnResult.ContinueListening
        }

        when (action) {
            LocalAction.Unheard -> return notUnderstood(mode)
            LocalAction.StopListening -> {
                confirm.clear()
                tts.speakAndWait("Going quiet.")
                return TurnResult.StopListening
            }
            LocalAction.EndSession -> {
                confirm.clear()
                status.log("Session ended by user")
                tts.speakAndWait("Okay. Say Hey Jarvis when you need me.")
                return TurnResult.EndSession
            }
            LocalAction.Cancel -> {
                confirm.clear()
                status.log("Cancelled")
                tts.speakAndWait("Okay.")
                return TurnResult.ContinueListening
            }
            is LocalAction.Speak -> {
                status.log("Local reply")
                status.setState(AssistantState.RESPONDING)
                tts.speakAndWait(action.spoken)
                return TurnResult.ContinueListening
            }
            null -> Unit
            else -> devices.run(action)?.let { return it }
        }

        val replyStarted = SystemClock.elapsedRealtime()
        val answer = try {
            ai.reply(transcript, memory.history())
        } catch (e: AiException) {
            speakError(e)
            return TurnResult.ContinueListening
        } catch (e: Exception) {
            status.log("Reply failed: ${e.javaClass.simpleName}")
            tts.speakAndWait("Something went wrong.")
            return TurnResult.ContinueListening
        }
        status.log("Reply ready (${SystemClock.elapsedRealtime() - replyStarted} ms)")
        taskGoal(answer)?.let { goal ->
            status.log("Model asked for a screen task")
            return devices.run(LocalAction.UiTask(goal)) ?: TurnResult.ContinueListening
        }
        memory.add(transcript, answer)
        status.setState(AssistantState.RESPONDING)
        tts.speakAndWait(answer)
        return TurnResult.ContinueListening
    }

    private suspend fun notUnderstood(mode: TurnMode): TurnResult {
        if (mode == TurnMode.Command) tts.speakAndWait("I didn't catch that.")
        return TurnResult.NotUnderstood
    }

    private fun taskGoal(answer: String): String? {
        val trimmed = answer.trim()
        if (!trimmed.startsWith(TASK_PREFIX, ignoreCase = true)) return null
        return trimmed.substring(TASK_PREFIX.length).trim().ifBlank { null }
    }

    /** The transcriber sometimes parrots its own prompt back on near-silence. */
    private fun looksLikePromptEcho(transcript: String): Boolean {
        val t = transcript.lowercase()
        return "personal assistant command" in t || t.trim('.', ' ').length < 2
    }

    private suspend fun speakError(error: AiException) {
        val spoken = when (error) {
            AiException.MissingKey -> "The OpenAI key is missing."
            AiException.Network -> "I couldn't reach the network."
            AiException.RejectedKey -> "The API key was rejected."
            is AiException.Http -> "The assistant service failed."
        }
        status.log("AI error: ${error.message}")
        tts.speakAndWait(spoken)
    }

    private fun normalizeConfirm(transcript: String): String {
        var t = transcript.lowercase().trim().trimEnd('.', '!', '?')
        for (prefix in listOf("hey jarvis", "hi jarvis", "jarvis")) {
            if (t.startsWith(prefix)) {
                t = t.removePrefix(prefix).trim().trimStart(',', '-').trim()
                break
            }
        }
        return t
    }

    private companion object {
        const val TASK_PREFIX = "TASK:"
    }
}
