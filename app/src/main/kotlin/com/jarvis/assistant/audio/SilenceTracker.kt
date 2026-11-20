package com.jarvis.assistant.audio

/** Ends a command capture after speech followed by a short silence, or a timeout. */
class SilenceTracker(
    private val speechRms: Float = 0.028f,
    private val minSpeechChunks: Int = 4,
    private val hangoverChunks: Int = 12,
    private val giveUpChunks: Int = 50,
    private val maxChunks: Int = 80,
) {
    private var chunks = 0
    private var speechChunks = 0
    private var silentAfterSpeech = 0
    private var heardSpeech = false

    fun shouldStop(rms: Float): Boolean {
        chunks++
        if (rms >= speechRms) {
            heardSpeech = true
            speechChunks++
            silentAfterSpeech = 0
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
}
