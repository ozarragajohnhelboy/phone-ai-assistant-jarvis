package com.jarvis.assistant.wakeword

import android.content.Context

/**
 * Abstraction over a local wake-word detector so engines (sherpa-onnx,
 * openWakeWord, Porcupine) can be benchmarked and swapped.
 */
interface WakeWordEngine : AutoCloseable {
    val name: String

    /**
     * Feed mono PCM samples in [-1, 1].
     * Returns the detected keyword, or null when nothing triggered.
     */
    fun accept(samples: FloatArray, sampleRate: Int): String?

    /**
     * Optional second view of the same chunk (for example a gained copy).
     * Default is to use [boosted] only.
     */
    fun accept(raw: FloatArray, boosted: FloatArray, sampleRate: Int): String? =
        accept(boosted, sampleRate)

    /** Drop in-flight audio so TTS bleed cannot poison the next listen. */
    fun reset() {}
}

object WakeWordEngineFactory {
    private const val SHERPA_CLASS = "com.jarvis.assistant.wakeword.SherpaKwsEngine"

    data class Result(val engine: WakeWordEngine, val note: String?)

    fun create(context: Context): Result =
        try {
            val engine = Class.forName(SHERPA_CLASS)
                .getConstructor(Context::class.java)
                .newInstance(context) as WakeWordEngine
            Result(engine, "Wake word: Hey Jarvis")
        } catch (e: ClassNotFoundException) {
            Result(EnergyTriggerEngine(), "sherpa-onnx AAR not bundled; using debug energy trigger")
        } catch (e: Throwable) {
            val cause = (e.cause ?: e)
            Result(
                EnergyTriggerEngine(),
                "sherpa-onnx failed to load (${cause.message}); using debug energy trigger",
            )
        }
}
