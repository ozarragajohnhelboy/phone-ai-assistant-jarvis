package com.jarvis.assistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.core.JarvisStatus
import com.jarvis.assistant.platform.WakePresentation
import com.jarvis.assistant.ui.home.HomeScreen
import com.jarvis.assistant.ui.theme.JarvisTheme
import com.jarvis.assistant.vault.SecretStore
import com.jarvis.assistant.voice.TtsSpeaker
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var status: JarvisStatus
    @Inject lateinit var tts: TtsSpeaker
    @Inject lateinit var secrets: SecretStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        enableEdgeToEdge()
        status.setHasApiKey(secrets.hasOpenAiKey())
        handleWakeIntent(intent)
        setContent {
            JarvisTheme {
                val snapshot by status.snapshot.collectAsStateWithLifecycle()
                HomeScreen(snapshot)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWakeIntent(intent)
    }

    private fun handleWakeIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(WakePresentation.EXTRA_FROM_WAKE, false) != true) return
        WakePresentation.dismissKeyguardIfLocked(this)
    }
}
