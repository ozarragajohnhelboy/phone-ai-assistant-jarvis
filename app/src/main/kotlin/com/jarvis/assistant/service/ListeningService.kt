package com.jarvis.assistant.service

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.agent.TurnMode
import com.jarvis.assistant.agent.TurnResult
import com.jarvis.assistant.agent.TurnRunner
import com.jarvis.assistant.audio.CommandBuffer
import com.jarvis.assistant.audio.NoiseFloor
import com.jarvis.assistant.audio.PcmRecorder
import com.jarvis.assistant.audio.SpeechBurstDetector
import com.jarvis.assistant.audio.WakeGain
import com.jarvis.assistant.core.AssistantState
import com.jarvis.assistant.core.JarvisStatus
import com.jarvis.assistant.voice.TtsSpeaker
import com.jarvis.assistant.wakeword.WakeWordEngineFactory
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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

    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var listenJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var commandBuffer: CommandBuffer? = null
    @Volatile private var sessionBusy = false
    @Volatile private var inSession = false
    @Volatile private var ignoreWakeUntil = 0L
    @Volatile private var noiseFloor = NoiseFloor.INITIAL

    override fun onCreate() {
        super.onCreate()
        active = true
    }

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

        commandBuffer = null
        sessionBusy = false
        inSession = false
        ignoreWakeUntil = 0L
        acquireWakeLock()
        status.setState(AssistantState.LISTENING)
        status.log("Service started")
        val previous = listenJob
        ensureScope()
        listenJob = scope.launch {
            previous?.join()
            delay(MIC_RELEASE_MS)
            listenLoop()
        }
    }

    private fun ensureScope() {
        if (!scope.isActive) {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        }
    }

    private suspend fun listenLoop() {
        val (engine, note) = WakeWordEngineFactory.create(this).let { it.engine to it.note }
        status.setEngine(engine.name)
        note?.let { status.log(it) }

        val chunkSamples = SAMPLE_RATE / 10 // 100 ms
        val mic = PcmRecorder(SAMPLE_RATE, chunkSamples) { status.log(it) }
        var opened = false
        var attempt = 0
        while (!opened && attempt < 8) {
            opened = mic.open()
            if (!opened) delay(150)
            attempt++
        }
        if (!opened) {
            status.log("AudioRecord failed to initialise")
            status.setState(AssistantState.ERROR)
            engine.close()
            stopSelf()
            return
        }

        val pcm = ShortArray(chunkSamples)
        val floats = FloatArray(chunkSamples)
        val wakeGain = WakeGain()
        val bursts = SpeechBurstDetector()
        var heartbeatAt = System.currentTimeMillis()
        var heartbeatPeak = 0f
        var silentChunks = 0
        var micHeld = true
        noiseFloor = NoiseFloor.INITIAL

        try {
            status.log("Listening with ${engine.name}")
            while (true) {
                currentCoroutineContext().ensureActive()
                if (sessionBusy) {
                    if (micHeld) {
                        mic.release()
                        micHeld = false
                        status.setInputLevel(0f)
                    }
                    delay(40)
                    continue
                }
                if (!micHeld) {
                    delay(MIC_SETTLE_MS)
                    var opened = false
                    var attempt = 0
                    while (!opened && attempt < 12) {
                        opened = mic.open()
                        if (!opened) delay(150)
                        else if (attempt > 0) status.log("Microphone resumed")
                        attempt++
                    }
                    if (!opened) {
                        status.log("Microphone still closed; retrying")
                        delay(400)
                        continue
                    }
                    engine.reset()
                    wakeGain.reset()
                    micHeld = true
                    silentChunks = 0
                }
                val read = mic.read(pcm)
                if (read <= 0) {
                    delay(40)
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
                    if (silentChunks >= SILENT_RESTART_CHUNKS) {
                        status.log("Microphone returned only silence; restarting it")
                        silentChunks = 0
                        mic.restartOnNextSource()
                        engine.reset()
                        continue
                    }
                } else {
                    silentChunks = 0
                }

                val chunk = if (read == floats.size) floats else floats.copyOf(read)
                val now = System.currentTimeMillis()
                val activeCommand = commandBuffer
                if (activeCommand == null || !activeCommand.heardSpeech()) {
                    noiseFloor = NoiseFloor.next(noiseFloor, rms)
                }
                when {
                    activeCommand != null -> activeCommand.accept(chunk, rms)
                    inSession -> Unit
                    now >= ignoreWakeUntil -> {
                        val keyword = try {
                            val raw = chunk.copyOf()
                            val gain = wakeGain.apply(chunk, chunk.size, rms, noiseFloor)
                            if (gain > 1.02f) engine.accept(raw, chunk, SAMPLE_RATE)
                            else engine.accept(raw, SAMPLE_RATE)
                        } catch (e: Throwable) {
                            status.log("Wake engine error: ${e.javaClass.simpleName}")
                            engine.reset()
                            null
                        }
                        if (keyword == null) {
                            bursts.accept(rms, noiseFloor)?.let { peak ->
                                status.log("Voice heard, no wake word (peak ${"%.3f".format(peak)})")
                            }
                        } else {
                            bursts.reset()
                        }
                        if (keyword != null) {
                            ignoreWakeUntil = now + COOLDOWN_MS
                            val buffer = CommandBuffer(noiseFloor)
                            commandBuffer = buffer
                            inSession = true
                            scope.launch { turns.prewarm() }
                            scope.launch { runTurnSafely(keyword, buffer) }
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
            mic.release()
            engine.close()
        }
    }

    /**
     * Whatever goes wrong inside a turn, the audio loop must return to wake-word
     * listening; a stuck buffer or busy flag would make Jarvis deaf until restart.
     */
    private suspend fun runTurnSafely(keyword: String, firstBuffer: CommandBuffer) {
        try {
            runTurn(keyword, firstBuffer)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status.log("Turn failed: ${e.javaClass.simpleName}")
        } finally {
            commandBuffer = null
            sessionBusy = false
            inSession = false
            ignoreWakeUntil = System.currentTimeMillis() + COOLDOWN_MS
            if (listenJob?.isActive == true) status.setState(AssistantState.LISTENING)
        }
    }

    private suspend fun runTurn(keyword: String, firstBuffer: CommandBuffer) {
        status.recordDetection()
        status.setState(AssistantState.WAKE_WORD_DETECTED)
        status.log("Wake word detected: $keyword")
        var buffer = firstBuffer
        var mode = TurnMode.Command
        var prompted = false
        var asked = false
        var lastActivity = SystemClock.elapsedRealtime()
        status.setState(AssistantState.RECORDING)
        status.log("Recording command (noise floor ${"%.3f".format(noiseFloor)})")
        while (true) {
            buffer.arm()
            val samples = buffer.awaitAudio(COMMAND_TIMEOUT_MS)
            val heard = buffer.heardSpeech()
            if (!heard && mode == TurnMode.Command && !prompted) {
                prompted = true
                tts.speakAndWait(getString(R.string.spoken_ack))
                delay(ACK_TAIL_MS)
                delay(MIC_SETTLE_MS)
                status.setState(AssistantState.RECORDING)
                status.log("Listening for command")
                buffer = openBuffer(PROMPTED_GIVE_UP_CHUNKS)
                continue
            }
            if (!heard && mode != TurnMode.Command) {
                // Quiet in an open session is normal; keep waiting without a wake word.
                if (SystemClock.elapsedRealtime() - lastActivity > SESSION_IDLE_LIMIT_MS) {
                    commandBuffer = null
                    status.setState(AssistantState.LISTENING)
                    status.log("Session idle for 30 minutes; back to wake-word listening")
                    return
                }
                buffer = openBuffer(SESSION_GIVE_UP_CHUNKS)
                continue
            }
            lastActivity = SystemClock.elapsedRealtime()
            commandBuffer = null
            sessionBusy = true
            val result = try {
                withTimeoutOrNull(TURN_TIMEOUT_MS) { turns.run(samples, SAMPLE_RATE, heard, mode) }
                    ?: run {
                        status.log("Turn timed out")
                        TurnResult.ContinueListening
                    }
            } finally {
                sessionBusy = false
                ignoreWakeUntil = System.currentTimeMillis() + COOLDOWN_MS
            }
            if (result is TurnResult.StopListening) {
                stopListening()
                return
            }
            if (result is TurnResult.EndSession || (result is TurnResult.NotUnderstood && mode == TurnMode.Command)) {
                status.setState(AssistantState.LISTENING)
                status.log("Back to wake-word listening")
                return
            }

            if (result is TurnResult.ContinueListening) {
                mode = when {
                    turns.awaitingConfirm() -> TurnMode.Open
                    !asked -> {
                        asked = true
                        TurnMode.AnswerMore
                    }
                    else -> TurnMode.Open
                }
                if (mode == TurnMode.AnswerMore) {
                    status.setState(AssistantState.RESPONDING)
                    tts.speakAndWait(getString(R.string.spoken_anything_else))
                    delay(ACK_TAIL_MS)
                }
            }
            delay(MIC_SETTLE_MS)
            status.setState(AssistantState.RECORDING)
            status.log(if (mode == TurnMode.AnswerMore) "Waiting for a reply" else "Session open")
            buffer = openBuffer(SESSION_GIVE_UP_CHUNKS)
        }
    }

    private fun openBuffer(giveUpChunks: Int): CommandBuffer {
        val next = CommandBuffer(noiseFloor, giveUpChunks = giveUpChunks)
        commandBuffer = next
        return next
    }

    private fun stopListening() {
        commandBuffer = null
        sessionBusy = false
        tts.stop()
        listenJob?.cancel()
        releaseWakeLock()
        status.setInputLevel(0f)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        active = false
        tts.stop()
        listenJob?.cancel()
        listenJob = null
        releaseWakeLock()
        scope.cancel()
        if (status.snapshot.value.state != AssistantState.ERROR) {
            status.setState(AssistantState.STOPPED)
            status.log("Service stopped")
        }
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
        private const val COOLDOWN_MS = 800L
        private const val ACK_TAIL_MS = 120L
        private const val MIC_SETTLE_MS = 350L
        private const val MIC_RELEASE_MS = 250L
        private const val COMMAND_TIMEOUT_MS = 45_000L
        /** After "Yes?" the user gets six seconds to start speaking. */
        private const val PROMPTED_GIVE_UP_CHUNKS = 60

        /** Open sessions never time out; this just bounds one idle capture window. */
        private const val SESSION_GIVE_UP_CHUNKS = 150

        /** Safety net so a forgotten open session does not transcribe room chatter all day. */
        private const val SESSION_IDLE_LIMIT_MS = 30 * 60_000L
        private const val TURN_TIMEOUT_MS = 150_000L
        private const val HEARTBEAT_MS = 30_000L
        private const val SILENT_RESTART_CHUNKS = 30 // 3 s of pure zeros

        @Volatile var active: Boolean = false
            private set

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ListeningService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            if (!active) return
            context.startService(Intent(context, ListeningService::class.java).setAction(ACTION_STOP))
        }
    }
}
