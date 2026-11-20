package com.jarvis.assistant.audio

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object WavEncoder {
    fun fromMonoPcm(samples: FloatArray, sampleRate: Int): ByteArray {
        val data = ByteArray(samples.size * 2)
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) {
            val clipped = s.coerceIn(-1f, 1f)
            buf.putShort((clipped * Short.MAX_VALUE).toInt().toShort())
        }
        val out = ByteArrayOutputStream(44 + data.size)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(36 + data.size)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1) // PCM
        header.putShort(1) // mono
        header.putInt(sampleRate)
        header.putInt(sampleRate * 2)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray())
        header.putInt(data.size)
        out.write(header.array())
        out.write(data)
        return out.toByteArray()
    }
}
