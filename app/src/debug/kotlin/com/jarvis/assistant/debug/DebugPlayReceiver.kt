package com.jarvis.assistant.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Log

/**
 * Debug builds only: plays a wav from the app files dir through the speaker so the
 * microphone path (wake word, command capture) can be exercised without a person.
 *
 * adb shell "am broadcast -a com.jarvis.assistant.DEBUG_PLAY --es file jv_hey.wav --ei volume 8 -p com.jarvis.assistant"
 */
class DebugPlayReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val name = intent.getStringExtra(EXTRA_FILE)?.takeIf { it.isNotBlank() } ?: return
        val path = java.io.File(context.filesDir, name).path
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val level = intent.getIntExtra(EXTRA_VOLUME, max).coerceIn(0, max)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
        runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                setDataSource(path)
                setOnCompletionListener { it.release() }
                setOnErrorListener { player, _, _ -> player.release(); true }
                prepare()
                start()
            }
        }.onFailure { Log.w(TAG, "play failed: ${it.javaClass.simpleName}: ${it.message}") }
    }

    private companion object {
        const val EXTRA_FILE = "file"
        const val EXTRA_VOLUME = "volume"
        const val TAG = "JarvisDebugPlay"
    }
}
