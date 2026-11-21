package com.jarvis.assistant.device

import android.content.Context
import android.media.AudioManager
import com.jarvis.assistant.ai.VolumeMove
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VolumeControl @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun apply(move: VolumeMove): String {
        val am = context.getSystemService(AudioManager::class.java)
            ?: return "I couldn't reach the volume control."
        val stream = AudioManager.STREAM_MUSIC
        return try {
            when (move) {
                VolumeMove.Up -> am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                VolumeMove.Down -> am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                VolumeMove.Mute -> am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                VolumeMove.Unmute -> am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                VolumeMove.Max -> am.setStreamVolume(stream, am.getStreamMaxVolume(stream), AudioManager.FLAG_SHOW_UI)
            }
            when (move) {
                VolumeMove.Mute -> "Muted."
                VolumeMove.Unmute -> "Unmuted."
                VolumeMove.Max -> "Volume is at maximum."
                VolumeMove.Up -> "Volume up."
                VolumeMove.Down -> "Volume down."
            }
        } catch (_: Exception) {
            "I couldn't change the volume."
        }
    }
}
