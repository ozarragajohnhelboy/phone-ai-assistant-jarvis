package com.jarvis.assistant.audio

import kotlin.math.max

/**
 * Ends a command capture after a real end-of-utterance pause, not a thinking
 * gap. Fillers like "uhm" / "ah" are quiet but must reset the silence timer.
 *
 * Thresholds scale with the room's noise floor so a noisy room still ends the
 * capture instead of waiting for the hard timeout.
 *
 * Chunks are 100 ms from the listening loop.
 */
class SilenceTracker(
    noiseFloor: Float = 0f,
    private val minSpeechChunks: Int = 3,
    private val hangoverChunks: Int = 16,
    private val giveUpChunks: Int = 50,
    private val maxChunks: Int = 150,
) {
    private val speechRms = max(MIN_SPEECH_RMS, noiseFloor * SPEECH_FACTOR)
    private val fillerRms = max(MIN_FILLER_RMS, noiseFloor * FILLER_FACTOR)

    private var chunks = 0
    private var speechChunks = 0
    private var silentAfterSpeech = 0
    private var lastActiveChunk = 0
    private var heardSpeech = false

    fun shouldStop(rms: Float): Boolean {
        chunks++
        val threshold = if (heardSpeech) fillerRms else speechRms
        if (rms >= threshold) {
            heardSpeech = true
            speechChunks++
            silentAfterSpeech = 0
            lastActiveChunk = chunks
        } else if (heardSpeech) {
            silentAfterSpeech++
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
    }
}
