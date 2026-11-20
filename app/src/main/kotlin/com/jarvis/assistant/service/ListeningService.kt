package com.jarvis.assistant.service

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.agent.TurnResult
import com.jarvis.assistant.agent.TurnRunner
import com.jarvis.assistant.audio.CommandBuffer
import com.jarvis.assistant.core.AssistantState
import com.jarvis.assistant.core.JarvisStatus
import com.jarvis.assistant.platform.WakePresentation
import com.jarvis.assistant.voice.TtsSpeaker
import com.jarvis.assistant.wakeword.WakeWordEngineFactory
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Microphone foreground service that continuously feeds audio to the local
 * wake-word engine. Audio never leaves the device here.
 *
 * Must be started while the app is visible (Android 14+ restricts starting
 * microphone foreground services from the background).
 */
@AndroidEntryPoint
class ListeningService : Service() {

    @Inject lateinit var status: JarvisStatus
    @Inject lateinit var tts: TtsSpeaker
    @Inject lateinit var turns: TurnRunner

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var listenJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var commandBuffer: CommandBuffer? = null
    @Volatile private var sessionBusy = false
    @Volatile private var ignoreWakeUntil = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopListening()
                return START_NOT_STICKY
            }
            ACTION_START -> startListening()
            else -> {
                // Restarted by the system without a visible activity: cannot legally
                // re-acquire the microphone, so shut down cleanly.
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startListening() {
        if (listenJob?.isActive == true) return

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            status.log("RECORD_AUDIO permission missing")
            status.setState(AssistantState.ERROR)
            stopSelf()
            return
        }

        try {
            ServiceCompat.startForeground(
                this,
                ListeningNotification.ID,
                ListeningNotification.build(this),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (e: Exception) {
            status.log("startForeground failed: ${e.javaClass.simpleName}: ${e.message}")
            status.setState(AssistantState.ERROR)
            stopSelf()
            return
        }

        acquireWakeLock()
        status.setState(AssistantState.LISTENING)
        status.log("Service started")
        listenJob = scope.launch { listenLoop() }
    }

    private suspend fun listenLoop() {
        val (engine, note) = WakeWordEngineFactory.create(this).let { it.engine to it.note }
        status.setEngine(engine.name)
        note?.let { status.log(it) }

        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        val chunkSamples = SAMPLE_RATE / 10 // 100 ms
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, chunkSamples * 2 * 4),
            )
        } catch (e: SecurityException) {
            status.log("AudioRecord denied: ${e.message}")
            status.setState(AssistantState.ERROR)
            engine.close()
            stopSelf()
            return
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            status.log("AudioRecord failed to initialise")
            status.setState(AssistantState.ERROR)
            record.release()
            engine.close()
            stopSelf()
            return
        }

        val pcm = ShortArray(chunkSamples)
        val floats = FloatArray(chunkSamples)
        var heartbeatAt = System.currentTimeMillis()
        var heartbeatPeak = 0f
        var silentChunks = 0

        try {
            record.startRecording()
            status.log("Listening with ${engine.name}")
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = record.read(pcm, 0, pcm.size)
                if (read <= 0) {
                    status.log("AudioRecord.read returned $read")
                    delay(100)
                    continue
                }

                var sumSq = 0.0
                for (i in 0 until read) {
                    val v = pcm[i] / 32768f
                    floats[i] = v
                    sumSq += v * v
                }
                val rms = sqrt(sumSq / read).toFloat()
                if (rms > heartbeatPeak) heartbeatPeak = rms
                status.setInputLevel(rms)

                if (rms == 0f) {
                    silentChunks++
                    if (silentChunks == SILENT_WARN_CHUNKS) {
                        status.log("WARNING: microphone returning pure silence (possibly blocked by OS)")
                    }
                } else {
                    silentChunks = 0
                }

                val chunk = if (read == floats.size) floats else floats.copyOf(read)
                val now = System.currentTimeMillis()
                val activeCommand = commandBuffer
                when {
                    sessionBusy -> Unit
                    activeCommand != null -> activeCommand.accept(chunk, rms)
                    now >= ignoreWakeUntil -> {
                        val keyword = engine.accept(chunk, SAMPLE_RATE)
                        if (keyword != null) {
                            ignoreWakeUntil = now + COOLDOWN_MS
                            val buffer = CommandBuffer()
                            commandBuffer = buffer
                            scope.launch { runTurn(keyword, buffer) }
                        }
                    }
                }

                if (now - heartbeatAt >= HEARTBEAT_MS && commandBuffer == null && !sessionBusy) {
                    status.log("alive, peak rms=${"%.3f".format(heartbeatPeak)}")
                    heartbeatAt = now
                    heartbeatPeak = 0f
                }
            }
        } finally {
            runCatching { record.stop() }
            record.release()
            engine.close()
        }
    }

    private suspend fun runTurn(keyword: String, buffer: CommandBuffer) {
        status.recordDetection()
        status.setState(AssistantState.WAKE_WORD_DETECTED)
        status.log("Wake word detected: $keyword")
        runCatching { WakePresentation.bringUiToFront(this) }
        tts.speakAndWait(getString(R.string.spoken_ack))
        delay(250)
        status.setState(AssistantState.RECORDING)
        status.log("Recording command")
        buffer.arm()
        val samples = buffer.awaitAudio()
        commandBuffer = null
        sessionBusy = true
        val result = try {
            turns.run(samples, SAMPLE_RATE, buffer.heardSpeech())
        } finally {
            sessionBusy = false
            ignoreWakeUntil = System.currentTimeMillis() + COOLDOWN_MS
        }
        if (result is TurnResult.StopListening) {
            stopListening()
            return
        }
        status.setState(AssistantState.LISTENING)
        status.log("Back to wake-word listening")
    }

    private fun stopListening() {
        listenJob?.cancel()
        releaseWakeLock()
        status.setInputLevel(0f)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        releaseWakeLock()
        if (status.snapshot.value.state != AssistantState.ERROR) {
            status.setState(AssistantState.STOPPED)
            status.log("Service stopped")
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Jarvis::WakeWord").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    companion object {
        const val ACTION_START = "com.jarvis.assistant.action.START"
        const val ACTION_STOP = "com.jarvis.assistant.action.STOP"

        private const val SAMPLE_RATE = 16000
        private const val COOLDOWN_MS = 2000L
        private const val HEARTBEAT_MS = 30_000L
        private const val SILENT_WARN_CHUNKS = 50 // 5 s of pure zeros

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ListeningService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ListeningService::class.java))
        }
    }
}
