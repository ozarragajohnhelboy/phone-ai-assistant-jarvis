package com.jarvis.assistant.device

import android.content.Context
import android.media.AudioManager
import com.jarvis.assistant.ai.VolumeMove
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Singleton
class VolumeControl @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun apply(move: VolumeMove, percent: Int?, ring: Boolean): String {
        val am = context.getSystemService(AudioManager::class.java)
            ?: return "I couldn't reach the volume control."
        val stream = if (ring) AudioManager.STREAM_RING else AudioManager.STREAM_MUSIC
        val label = if (ring) "Ringer" else "Volume"
        val top = am.getStreamMaxVolume(stream)
        val current = am.getStreamVolume(stream)
        val step = max(1, (top * STEP_FRACTION).roundToInt())
        return try {
            when (move) {
                VolumeMove.Mute -> {
                    am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                    "$label muted."
                }
                VolumeMove.Unmute -> {
                    am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                    "$label back on."
                }
                else -> {
                    val target = when (move) {
                        VolumeMove.Up -> min(top, current + step)
                        VolumeMove.Down -> max(0, current - step)
                        VolumeMove.Max -> top
                        VolumeMove.Min -> 0
                        VolumeMove.Set -> ((percent ?: 50) * top / 100.0).roundToInt()
                        else -> current
                    }
                    am.setStreamVolume(stream, target.coerceIn(0, top), AudioManager.FLAG_SHOW_UI)
                    val now = am.getStreamVolume(stream)
                    "$label at ${(now * 100.0 / top).roundToInt()} percent."
                }
            }
        } catch (_: SecurityException) {
            "Android won't let me change the ringer while Do Not Disturb is on."
        } catch (_: Exception) {
            "I couldn't change the volume."
        }
    }

    private companion object {
        /** A spoken "louder" should be audible, not a single hardware-key notch. */
        const val STEP_FRACTION = 0.2
    }
}
