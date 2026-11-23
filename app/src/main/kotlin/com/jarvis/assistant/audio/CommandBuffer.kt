package com.jarvis.assistant.audio

import kotlin.math.min
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Collects PCM from the moment a wake word fires so a command in the same
 * breath ("Hey Jarvis, open Chrome") is not dropped while waiting to prompt.
 */
class CommandBuffer(
    noiseFloor: Float = 0f,
    giveUpChunks: Int = 20,
    hangoverChunks: Int = 50,
    maxChunks: Int = 300,
) {
    private val chunks = ArrayList<FloatArray>()
    private val tracker = SilenceTracker(
        noiseFloor,
        giveUpChunks = giveUpChunks,
        hangoverChunks = hangoverChunks,
        maxChunks = maxChunks,
    )
    private val finished = CompletableDeferred<FloatArray>()
    @Volatile var armed = true
        private set

    fun arm() {
        armed = true
    }

    @Synchronized
    fun accept(samples: FloatArray, rms: Float) {
        if (!armed || finished.isCompleted) return
        chunks += samples.copyOf()
        if (tracker.shouldStop(rms)) {
            finished.complete(flatten())
        }
    }

    suspend fun awaitAudio(timeoutMs: Long): FloatArray {
        val got = withTimeoutOrNull(timeoutMs) { finished.await() }
        if (got != null) return got
        synchronized(this) {
            if (!finished.isCompleted) finished.complete(flatten())
        }
        return finished.await()
    }

    @Synchronized
    fun heardSpeech(): Boolean = tracker.heardSpeech()

    /** Drops the trailing silence so less audio is uploaded and transcribed. */
    private fun flatten(): FloatArray {
        val keep = if (tracker.heardSpeech()) {
            min(chunks.size, tracker.lastActiveChunk() + TAIL_CHUNKS)
        } else {
            chunks.size
        }
        val used = chunks.subList(0, keep)
        val out = FloatArray(used.sumOf { it.size })
        var i = 0
        for (c in used) {
            c.copyInto(out, i)
            i += c.size
        }
        return out
    }

    private companion object {
        const val TAIL_CHUNKS = 3
    }
}
