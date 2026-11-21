package com.jarvis.assistant.wakeword

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig

/**
 * Local sherpa-onnx keyword spotter for "Hey Jarvis".
 *
 * Model: sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01 (int8).
 * Audio never leaves the device.
 *
 * Two streams share one model: one hears the raw mic, the other a gained copy
 * so quiet speech still reaches the keyword threshold.
 */
class SherpaKwsEngine(context: Context) : WakeWordEngine {

    override val name = "sherpa-onnx KWS"

    private val spotter: KeywordSpotter
    private var rawStream: OnlineStream
    private var boostedStream: OnlineStream

    init {
        val dir = "kws"
        val config = KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "$dir/encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                    decoder = "$dir/decoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                    joiner = "$dir/joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                ),
                tokens = "$dir/tokens.txt",
                modelType = "zipformer2",
                numThreads = 2,
            ),
            keywordsFile = "$dir/keywords.txt",
            keywordsScore = 1.75f,
            keywordsThreshold = 0.25f,
        )
        spotter = KeywordSpotter(assetManager = context.assets, config = config)
        rawStream = newStream()
        boostedStream = newStream()
    }

    override fun accept(samples: FloatArray, sampleRate: Int): String? =
        decode(rawStream, samples, sampleRate)

    override fun accept(raw: FloatArray, boosted: FloatArray, sampleRate: Int): String? {
        decode(rawStream, raw, sampleRate)?.let { return it }
        return decode(boostedStream, boosted, sampleRate)
    }

    override fun reset() {
        runCatching {
            rawStream.release()
            boostedStream.release()
            rawStream = newStream()
            boostedStream = newStream()
        }
    }

    override fun close() {
        rawStream.release()
        boostedStream.release()
        spotter.release()
    }

    private fun decode(stream: OnlineStream, samples: FloatArray, sampleRate: Int): String? {
        if (stream.ptr == 0L) return null
        stream.acceptWaveform(samples, sampleRate)
        while (spotter.isReady(stream)) {
            spotter.decode(stream)
        }
        val keyword = spotter.getResult(stream).keyword
        if (keyword.isNotEmpty()) {
            spotter.reset(rawStream)
            spotter.reset(boostedStream)
            return keyword
        }
        return null
    }

    private fun newStream(): OnlineStream {
        val stream = spotter.createStream()
        check(stream.ptr != 0L) { "Failed to create keyword stream" }
        return stream
    }

    private companion object {
        const val SAMPLE_RATE = 16000
    }
}
