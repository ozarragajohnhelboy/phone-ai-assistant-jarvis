package com.jarvis.assistant.audio

import kotlin.math.max

/**
 * Lifts quiet speech before it reaches the wake-word model, which only triggers
 * reliably on a strong signal. Idle noise is left alone so it is not amplified into
 * false triggers. Only the wake-word feed uses this; the command recording is untouched.
 */
class WakeGain(
    private val target: Float = 0.12f,
    private val maxGain: Float = 8f,
    private val holdChunks: Int = 12,
) {
    private var level = 0f
    private var holdLeft = 0

    /** Scales [samples] in place and returns the gain that was applied. */
    fun apply(samples: FloatArray, count: Int, rms: Float, noiseFloor: Float): Float {
        val gate = max(MIN_GATE, noiseFloor * GATE_FACTOR)
        if (rms >= gate) {
            level = if (rms > level) rms else level * 0.9f + rms * 0.1f
            holdLeft = holdChunks
        } else if (holdLeft > 0) {
            holdLeft--
        } else {
            level = 0f
        }
        val gain = if (level > 0f) (target / level).coerceIn(1f, maxGain) else 1f
        if (gain > 1f) {
            for (i in 0 until count) {
                samples[i] = (samples[i] * gain).coerceIn(-1f, 1f)
            }
        }
        return gain
    }

    fun reset() {
        level = 0f
        holdLeft = 0
    }

    private companion object {
        const val MIN_GATE = 0.012f
        const val GATE_FACTOR = 2.5f
    }
}
