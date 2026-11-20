package com.jarvis.assistant.audio

import kotlin.math.max

/**
 * Reports when the microphone heard a sustained burst that looks like speech while no wake
 * word fired, so a person can tell "mic is deaf" apart from "wake word did not trigger".
 * Reports are rate limited so ambient talk does not flood the event log.
 */
class SpeechBurstDetector(
    private val minChunks: Int = 4,
    private val minGapChunks: Int = 30,
) {
    private var run = 0
    private var runPeak = 0f
    private var sinceReport = minGapChunks

    /** Returns the burst's peak level once it ends and qualifies, otherwise null. */
    fun accept(rms: Float, noiseFloor: Float): Float? {
        sinceReport++
        val gate = max(MIN_GATE, noiseFloor * GATE_FACTOR)
        if (rms >= gate) {
            run++
            if (rms > runPeak) runPeak = rms
            return null
        }
        val peak = runPeak
        val qualified = run >= minChunks && sinceReport >= minGapChunks
        run = 0
        runPeak = 0f
        if (!qualified) return null
        sinceReport = 0
        return peak
    }

    fun reset() {
        run = 0
        runPeak = 0f
    }

    private companion object {
        const val MIN_GATE = 0.03f
        const val GATE_FACTOR = 4f
    }
}
