package com.jarvis.assistant.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** On-device speech. Used for the wake-word acknowledgement; no cloud involved. */
@Singleton
class TtsSpeaker @Inject constructor(
    @ApplicationContext private val context: Context,
) : TextToSpeech.OnInitListener {

    private val pending = ConcurrentLinkedQueue<Pair<String, String>>()
    private val waiters = ConcurrentHashMap<String, CancellableContinuation<Unit>>()
    private val utteranceSeq = AtomicInteger()
    private val readyGate = CompletableDeferred<Boolean>()
    private val speakMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    @Volatile private var ready = false
    private val tts = TextToSpeech(context, this)
    private var focusRequest: AudioFocusRequest? = null

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            if (!readyGate.isCompleted) readyGate.complete(false)
            return
        }
        val result = tts.setLanguage(Locale.US)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.language = Locale.getDefault()
        }
        applyMaleVoice()
        tts.setAudioAttributes(assistantAttrs())
        tts.setSpeechRate(1.0f)
        tts.setOnUtteranceProgressListener(utteranceListener)
        ready = true
        if (!readyGate.isCompleted) readyGate.complete(true)
        while (true) {
            val next = pending.poll() ?: break
            speakNow(next.first, next.second)
        }
    }

    fun stop() {
        pending.clear()
        mainHandler.post { runCatching { tts.stop() } }
        waiters.keys.toList().forEach { complete(it) }
        abandonFocus()
    }

    fun speak(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val id = nextId()
        if (!ready) pending.add(trimmed to id) else mainHandler.post { speakNow(trimmed, id) }
    }

    suspend fun speakAndWait(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        if (!ready) {
            val ok = withTimeoutOrNull(2_500) { readyGate.await() } == true
            if (!ok) return
        }
        val timeoutMs = (1_800L + trimmed.length * 70L).coerceIn(2_500L, 18_000L)
        speakMutex.withLock {
            try {
                requestFocus()
                val finished = withTimeoutOrNull(timeoutMs) {
                    suspendCancellableCoroutine { cont ->
                        val id = nextId()
                        waiters[id] = cont
                        cont.invokeOnCancellation {
                            waiters.remove(id)
                            mainHandler.post { runCatching { tts.stop() } }
                        }
                        mainHandler.post {
                            val queued = tts.speak(trimmed, TextToSpeech.QUEUE_FLUSH, null, id)
                            if (queued != TextToSpeech.SUCCESS) complete(id)
                        }
                    }
                }
                if (finished == null) {
                    mainHandler.post { runCatching { tts.stop() } }
                }
            } finally {
                abandonFocus()
            }
        }
    }

    private fun speakNow(text: String, utteranceId: String) {
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    private fun complete(utteranceId: String?) {
        val id = utteranceId ?: return
        val cont = waiters.remove(id) ?: return
        if (cont.isActive) cont.resume(Unit)
    }

    private val utteranceListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) = complete(utteranceId)

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = complete(utteranceId)

        override fun onError(utteranceId: String?, errorCode: Int) = complete(utteranceId)

        override fun onStop(utteranceId: String?, interrupted: Boolean) = complete(utteranceId)
    }

    private fun requestFocus() {
        val attrs = assistantAttrs()
        if (Build.VERSION.SDK_INT >= 26) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
            )
        }
    }

    private fun abandonFocus() {
        val req = focusRequest
        focusRequest = null
        if (Build.VERSION.SDK_INT >= 26 && req != null) {
            audioManager.abandonAudioFocusRequest(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(null)
        }
        audioManager.mode = AudioManager.MODE_NORMAL
    }

    private fun assistantAttrs(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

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
            .sortedWith(
                compareByDescending<Voice> { it.locale.country.equals("GB", true) }
                    .thenByDescending { it.quality },
            )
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
