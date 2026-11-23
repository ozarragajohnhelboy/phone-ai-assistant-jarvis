package com.jarvis.assistant.audio

import kotlin.math.abs
import kotlin.math.max

/**
 * Ends a command capture when spoken words stop. Steady room noise (fan, wind,
 * road hum) must not keep the recorder open: only changing energy counts as
 * speech or a filler like "uhm".
 *
 * Chunks are 100 ms from the listening loop. After speech, hangover is ~5 s so a
 * short pause while thinking is not treated as the end of the command. Trailing
 * silence is trimmed before upload.
 */
class SilenceTracker(
    noiseFloor: Float = 0f,
    private val minSpeechChunks: Int = 3,
    private val hangoverChunks: Int = 50,
    private val giveUpChunks: Int = 20,
    private val maxChunks: Int = 300,
) {
    private val speechRms = max(MIN_SPEECH_RMS, noiseFloor * SPEECH_FACTOR)
    private val fillerRms = max(MIN_FILLER_RMS, noiseFloor * FILLER_FACTOR)
    private val steadyDelta = max(MIN_STEADY_DELTA, noiseFloor * STEADY_FACTOR)

    private var chunks = 0
    private var speechChunks = 0
    private var silentAfterSpeech = 0
    private var lastActiveChunk = 0
    private var heardSpeech = false
    private var prevRms = noiseFloor
    private var steadyRun = 0
    private var modulatingChunks = 0

    fun shouldStop(rms: Float): Boolean {
        chunks++
        val changing = abs(rms - prevRms) >= steadyDelta
        prevRms = rms
        if (changing) steadyRun = 0 else steadyRun++

        val loudEnough = rms >= if (heardSpeech) fillerRms else speechRms
        val onset = loudEnough && changing
        val continuing = heardSpeech && loudEnough && steadyRun < STEADY_VOICE_CHUNKS
        when {
            onset -> {
                modulatingChunks++
                speechChunks++
                silentAfterSpeech = 0
                lastActiveChunk = chunks
                if (modulatingChunks >= MIN_MODULATING_CHUNKS) heardSpeech = true
            }
            continuing -> {
                speechChunks++
                silentAfterSpeech = 0
                lastActiveChunk = chunks
            }
            heardSpeech -> silentAfterSpeech++
            else -> modulatingChunks = 0
        }

        if (chunks >= maxChunks) return true
        if (!heardSpeech && chunks >= giveUpChunks) return true
        return heardSpeech &&
            speechChunks >= minSpeechChunks &&
            silentAfterSpeech >= hangoverChunks
    }

    fun heardSpeech(): Boolean = heardSpeech

    /** 1-based index of the last chunk that counted as speech or filler. */
    fun lastActiveChunk(): Int = lastActiveChunk

    private companion object {
        const val MIN_SPEECH_RMS = 0.018f
        const val MIN_FILLER_RMS = 0.010f
        const val SPEECH_FACTOR = 3.5f
        const val FILLER_FACTOR = 2.2f
        const val MIN_STEADY_DELTA = 0.006f
        const val STEADY_FACTOR = 0.9f
        /** A held vowel may be flat for a few chunks; longer than this is drone. */
        const val STEADY_VOICE_CHUNKS = 4
        /** One loud step (a door, the fan spinning up) is not a word. */
        const val MIN_MODULATING_CHUNKS = 2
    }
}
