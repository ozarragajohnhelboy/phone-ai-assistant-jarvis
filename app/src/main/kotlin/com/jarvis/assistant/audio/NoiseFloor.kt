package com.jarvis.assistant.audio

/**
 * Tracks ambient loudness while idle: drops quickly into quiet moments and
 * rises slowly so a passing voice does not become the new floor.
 */
object NoiseFloor {
    const val INITIAL = 0.005f
    private const val MIN = 0.002f
    private const val MAX = 0.05f

    fun next(current: Float, rms: Float): Float {
        val blended = if (rms < current) {
            current * 0.9f + rms * 0.1f
        } else {
            current * 0.995f + rms * 0.005f
        }
        return blended.coerceIn(MIN, MAX)
    }
}
