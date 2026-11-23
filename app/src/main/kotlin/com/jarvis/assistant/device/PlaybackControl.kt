package com.jarvis.assistant.device

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.view.KeyEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Pauses whatever is holding audio focus (YouTube, music apps, etc.). */
@Singleton
class PlaybackControl @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun pause(): String {
        val am = context.getSystemService(AudioManager::class.java)
            ?: return "I couldn't reach playback controls."
        send(am, KeyEvent.KEYCODE_MEDIA_PAUSE)
        send(am, KeyEvent.KEYCODE_MEDIA_STOP)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .build()
        am.requestAudioFocus(focus)
        am.abandonAudioFocusRequest(focus)
        return "Paused."
    }

    private fun send(am: AudioManager, code: Int) {
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}
