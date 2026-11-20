package com.jarvis.assistant.voice

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** On-device speech. Used for the wake-word acknowledgement; no cloud involved. */
@Singleton
class TtsSpeaker @Inject constructor(
    @ApplicationContext context: Context,
) : TextToSpeech.OnInitListener {

    private val pending = ConcurrentLinkedQueue<String>()
    private val utteranceSeq = AtomicInteger()
    @Volatile private var ready = false
    private val tts = TextToSpeech(context, this)

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val result = tts.setLanguage(Locale.US)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.language = Locale.getDefault()
        }
        applyMaleVoice()
        tts.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        tts.setSpeechRate(0.92f)
        ready = true
        while (true) {
            val next = pending.poll() ?: break
            speakNow(next, nextId())
        }
    }

    fun speak(text: String) {
        if (!ready) pending.add(text) else speakNow(text, nextId())
    }

    suspend fun speakAndWait(text: String) {
        withTimeoutOrNull(12_000) {
            suspendCancellableCoroutine { cont ->
                val id = nextId()
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == id && cont.isActive) cont.resume(Unit)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (utteranceId == id && cont.isActive) cont.resume(Unit)
                    }
                })
                if (!ready) {
                    pending.add(text)
                    if (cont.isActive) cont.resume(Unit)
                } else {
                    speakNow(text, id)
                }
            }
        }
    }

    private fun speakNow(text: String, utteranceId: String) {
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    private fun nextId(): String = "jarvis-${utteranceSeq.incrementAndGet()}"

    private fun applyMaleVoice() {
        val voices = tts.voices ?: emptySet()
        val localEnglish = voices.filter { voice ->
            !voice.isNetworkConnectionRequired &&
                voice.locale.language.equals("en", ignoreCase = true)
        }
        val namedMale = localEnglish
            .filter { it.isNamedMale() && !it.isNamedFemale() }
            .maxByOrNull { it.quality }
        val notFemale = localEnglish
            .filter { !it.isNamedFemale() }
            .sortedWith(compareByDescending<Voice> { it.locale.country.equals("GB", true) }.thenByDescending { it.quality })
            .firstOrNull()
        val chosen = namedMale ?: notFemale
        if (chosen != null) {
            tts.voice = chosen
            Log.i(TAG, "TTS voice ${chosen.name} locale=${chosen.locale}")
        }
        tts.setPitch(if (namedMale != null) 0.90f else 0.78f)
    }

    private fun Voice.isNamedMale(): Boolean {
        val n = name.lowercase(Locale.US)
        return "male" in n || "man" in n || n.contains("-m-")
    }

    private fun Voice.isNamedFemale(): Boolean {
        val n = name.lowercase(Locale.US)
        return "female" in n || "woman" in n || "girl" in n || n.contains("-f-")
    }

    private companion object {
        const val TAG = "JarvisTts"
    }
}
