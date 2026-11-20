package com.jarvis.assistant.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvis.assistant.agent.TurnResult
import com.jarvis.assistant.agent.TurnRunner
import com.jarvis.assistant.core.AssistantState
import com.jarvis.assistant.core.JarvisStatus
import com.jarvis.assistant.service.ListeningService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Debug builds only: runs a typed command through the same pipeline as speech so
 * device actions can be verified over adb without talking to the phone.
 *
 * adb shell am broadcast -a com.jarvis.assistant.DEBUG_COMMAND --es text "open chrome" -p com.jarvis.assistant
 */
@AndroidEntryPoint
class DebugCommandReceiver : BroadcastReceiver() {

    @Inject lateinit var turns: TurnRunner
    @Inject lateinit var status: JarvisStatus

    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra(EXTRA_TEXT)?.trim().orEmpty()
        if (text.isEmpty()) return
        val pending = goAsync()
        scope.launch {
            try {
                if (turns.handleTranscript(text) is TurnResult.StopListening) {
                    ListeningService.stop(context)
                }
            } finally {
                val live = status.snapshot.value.state
                if (live == AssistantState.EXECUTING ||
                    live == AssistantState.RESPONDING ||
                    live == AssistantState.PROCESSING
                ) {
                    status.setState(
                        if (ListeningService.active) AssistantState.LISTENING
                        else AssistantState.STOPPED,
                    )
                }
                pending.finish()
            }
        }
    }

    private companion object {
        const val EXTRA_TEXT = "text"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
