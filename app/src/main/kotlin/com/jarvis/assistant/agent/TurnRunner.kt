package com.jarvis.assistant.agent

import com.jarvis.assistant.ai.AiException
import com.jarvis.assistant.ai.AiProvider
import com.jarvis.assistant.ai.ConversationMemory
import com.jarvis.assistant.ai.LocalAction
import com.jarvis.assistant.ai.LocalCommands
import com.jarvis.assistant.audio.WavEncoder
import com.jarvis.assistant.core.AssistantState
import com.jarvis.assistant.core.JarvisStatus
import com.jarvis.assistant.voice.TtsSpeaker
import javax.inject.Inject
import javax.inject.Singleton

sealed interface TurnResult {
    data object ContinueListening : TurnResult
    data object StopListening : TurnResult
}

@Singleton
class TurnRunner @Inject constructor(
    private val ai: AiProvider,
    private val memory: ConversationMemory,
    private val tts: TtsSpeaker,
    private val status: JarvisStatus,
) {
    private val local = LocalCommands()

    suspend fun run(samples: FloatArray, sampleRate: Int, heardSpeech: Boolean): TurnResult {
        if (!heardSpeech || samples.size < sampleRate / 4) {
            status.log("No speech after wake")
            tts.speakAndWait("I didn't catch that.")
            return TurnResult.ContinueListening
        }
        status.setState(AssistantState.PROCESSING)
        status.log("Transcribing command")
        val wav = WavEncoder.fromMonoPcm(samples, sampleRate)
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
        if (transcript.isBlank()) {
            tts.speakAndWait("I didn't catch that.")
            return TurnResult.ContinueListening
        }
        status.setLastHeard(transcript)
        status.log("Heard: $transcript")

        when (local.interpret(transcript)) {
            LocalAction.Unheard -> {
                tts.speakAndWait("I didn't catch that.")
                return TurnResult.ContinueListening
            }
            LocalAction.StopListening -> {
                tts.speakAndWait("Going quiet.")
                return TurnResult.StopListening
            }
            null -> Unit
        }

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
        memory.add(transcript, answer)
        status.setState(AssistantState.RESPONDING)
        status.log("Reply ready")
        tts.speakAndWait(answer)
        return TurnResult.ContinueListening
    }

    private suspend fun speakError(error: AiException) {
        val spoken = when (error) {
            AiException.MissingKey -> "Add your OpenAI key in settings first."
            AiException.Network -> "I couldn't reach the network."
            AiException.RejectedKey -> "The API key was rejected. Update it in settings."
            is AiException.Http -> "The assistant service failed."
        }
        status.log("AI error: ${error.message}")
        tts.speakAndWait(spoken)
    }
}
