package com.jarvis.assistant

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.core.AssistantState
import com.jarvis.assistant.core.JarvisStatus
import com.jarvis.assistant.service.ListeningService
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

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        status.setHasApiKey(secrets.hasOpenAiKey())
        setContent {
            JarvisTheme {
                val snapshot by status.snapshot.collectAsStateWithLifecycle()
                HomeScreen(
                    snapshot,
                    onLog = status::log,
                    onArm = ::armListener,
                    onStop = ::stopListening,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        status.setHasApiKey(secrets.hasOpenAiKey())
        if (!ListeningService.active) {
            val state = status.snapshot.value.state
            if (state != AssistantState.STOPPED && state != AssistantState.ERROR) {
                status.setState(AssistantState.STOPPED)
            }
        }
    }

    private fun armListener() {
        ListeningService.start(this)
        // Start the microphone FGS while this screen is still visible, then
        // send the task back so Jarvis does not sit in the foreground.
        mainHandler.postDelayed({ moveTaskToBack(true) }, SEND_BACK_MS)
    }

    private fun stopListening() {
        ListeningService.stop(this)
        if (status.snapshot.value.state != AssistantState.ERROR) {
            status.setState(AssistantState.STOPPED)
            status.log("Stopped")
        }
    }

    private companion object {
        const val SEND_BACK_MS = 400L
    }
}
