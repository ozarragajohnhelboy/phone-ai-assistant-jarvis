package com.jarvis.assistant.audio

import kotlinx.coroutines.CompletableDeferred

/** Collects PCM after the acknowledgement finishes speaking. */
class CommandBuffer {
    private val chunks = ArrayList<FloatArray>()
    private val tracker = SilenceTracker()
    private val finished = CompletableDeferred<FloatArray>()
    @Volatile var armed = false
        private set

    fun arm() {
        armed = true
    }

    fun accept(samples: FloatArray, rms: Float) {
        if (!armed || finished.isCompleted) return
        chunks += samples.copyOf()
        if (tracker.shouldStop(rms)) {
            finished.complete(flatten())
        }
    }

    suspend fun awaitAudio(): FloatArray = finished.await()

    fun heardSpeech(): Boolean = tracker.heardSpeech()

    private fun flatten(): FloatArray {
        val total = chunks.sumOf { it.size }
        val out = FloatArray(total)
        var i = 0
        for (c in chunks) {
            c.copyInto(out, i)
            i += c.size
        }
        return out
    }
}
