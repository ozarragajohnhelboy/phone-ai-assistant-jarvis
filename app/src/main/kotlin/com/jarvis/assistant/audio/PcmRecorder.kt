package com.jarvis.assistant.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder

/**
 * Owns a 16 kHz mono [AudioRecord]. Samsung devices often leave the recorder
 * dead after TTS; callers should [release] around speech and [open] again.
 */
class PcmRecorder(
    private val sampleRate: Int,
    private val chunkSamples: Int,
    private val onEvent: (String) -> Unit = {},
) {
    private var record: AudioRecord? = null
    private var consecutiveBadReads = 0
    private var sourceIndex = 0

    val isOpen: Boolean
        get() = record?.state == AudioRecord.STATE_INITIALIZED

    @SuppressLint("MissingPermission")
    fun open(): Boolean {
        release()
        repeat(SOURCES.size) {
            val source = SOURCES[sourceIndex]
            if (openWith(source)) return true
            sourceIndex = (sourceIndex + 1) % SOURCES.size
        }
        return false
    }

    @SuppressLint("MissingPermission")
    private fun openWith(source: Int): Boolean {
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) return false
        val rec = try {
            AudioRecord(
                source,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, chunkSamples * 2 * 4),
            )
        } catch (_: SecurityException) {
            return false
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }
        return try {
            rec.startRecording()
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                rec.release()
                false
            } else {
                record = rec
                consecutiveBadReads = 0
                true
            }
        } catch (_: IllegalStateException) {
            rec.release()
            false
        }
    }

    /** Reopens on the next audio source; used when the current one only returns silence. */
    fun restartOnNextSource(): Boolean {
        sourceIndex = (sourceIndex + 1) % SOURCES.size
        return open()
    }

    fun read(pcm: ShortArray): Int {
        val rec = record ?: return 0
        val n = rec.read(pcm, 0, pcm.size)
        if (n > 0) {
            consecutiveBadReads = 0
            return n
        }
        consecutiveBadReads++
        if (consecutiveBadReads >= BAD_READS_BEFORE_RESTART) {
            consecutiveBadReads = 0
            if (open()) onEvent("Microphone recovered")
        }
        return n
    }

    fun release() {
        val rec = record ?: return
        record = null
        runCatching { rec.stop() }
        rec.release()
    }

    private companion object {
        const val BAD_READS_BEFORE_RESTART = 3
        val SOURCES = intArrayOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
        )
    }
}
