package com.jarvis.assistant.wakeword

import kotlin.math.sqrt

/**
 * DEBUG ONLY. Fires on a short burst of loud sound (e.g. a clap or a loud word).
 * It exists so the foreground service, screen-off behaviour and battery can be
 * validated on the device before the real wake-word model is wired in.
 */
class EnergyTriggerEngine(
    private val rmsThreshold: Float = 0.07f,
    private val requiredLoudChunks: Int = 2,
) : WakeWordEngine {

    override val name = "EnergyTrigger (debug)"

    private var loudChunks = 0

    override fun accept(samples: FloatArray, sampleRate: Int): String? {
        var sum = 0.0
        for (s in samples) sum += s * s
        val rms = sqrt(sum / samples.size).toFloat()
        loudChunks = if (rms > rmsThreshold) loudChunks + 1 else 0
        if (loudChunks >= requiredLoudChunks) {
            loudChunks = 0
            return "loud_burst"
        }
        return null
    }

    override fun reset() {
        loudChunks = 0
    }

    override fun close() = Unit
}
