package com.jarvis.assistant.agent

import com.jarvis.assistant.access.AccessibilityHub
import com.jarvis.assistant.access.KeyguardGate
import com.jarvis.assistant.access.KeyguardPrepare
import com.jarvis.assistant.ai.LocalAction
import com.jarvis.assistant.apps.AppLauncher
import com.jarvis.assistant.apps.LaunchOutcome
import com.jarvis.assistant.core.AssistantState
import com.jarvis.assistant.core.JarvisStatus
import com.jarvis.assistant.voice.TtsSpeaker
import javax.inject.Inject
import javax.inject.Singleton

/** Phase 3 device actions. Never types a lock-screen PIN. */
@Singleton
class DeviceActor @Inject constructor(
    private val keyguard: KeyguardGate,
    private val apps: AppLauncher,
    private val hub: AccessibilityHub,
    private val tts: TtsSpeaker,
    private val status: JarvisStatus,
) {
    suspend fun run(action: LocalAction): TurnResult? {
        return when (action) {
            LocalAction.PinRefused -> {
                status.log("PIN unlock refused")
                tts.speakAndWait("I cannot enter your PIN. Unlock the phone yourself.")
                TurnResult.ContinueListening
            }
            LocalAction.Unlock -> unlock()
            LocalAction.GoHome -> global("home") { hub.service?.goHome() == true }
            LocalAction.GoBack -> global("back") { hub.service?.goBack() == true }
            is LocalAction.OpenApp -> openApp(action.name)
            else -> null
        }
    }

    private suspend fun unlock(): TurnResult {
        status.setState(AssistantState.EXECUTING)
        return when (keyguard.prepareForControl()) {
            KeyguardPrepare.Ready -> {
                status.log("Lock screen cleared")
                tts.speakAndWait("Phone is open.")
                TurnResult.ContinueListening
            }
            KeyguardPrepare.NeedsUserUnlock -> {
                tts.speakAndWait("Unlock the phone yourself. I cannot enter a PIN.")
                TurnResult.ContinueListening
            }
            KeyguardPrepare.NeedsAccessibility -> {
                tts.speakAndWait("Enable Jarvis in Accessibility settings first.")
                TurnResult.ContinueListening
            }
            KeyguardPrepare.SwipeFailed -> {
                tts.speakAndWait("I couldn't swipe the lock screen.")
                TurnResult.ContinueListening
            }
        }
    }

    private suspend fun openApp(name: String): TurnResult {
        status.setState(AssistantState.EXECUTING)
        when (keyguard.prepareForControl()) {
            KeyguardPrepare.NeedsUserUnlock -> {
                tts.speakAndWait("Unlock the phone first, then ask me to open $name.")
                return TurnResult.ContinueListening
            }
            KeyguardPrepare.NeedsAccessibility -> {
                if (keyguard.isLocked()) {
                    tts.speakAndWait("Enable Jarvis in Accessibility settings so I can swipe the lock screen.")
                    return TurnResult.ContinueListening
                }
            }
            KeyguardPrepare.SwipeFailed -> {
                tts.speakAndWait("I couldn't swipe the lock screen.")
                return TurnResult.ContinueListening
            }
            KeyguardPrepare.Ready -> Unit
        }
        return when (val outcome = apps.launch(name)) {
            is LaunchOutcome.Opened -> {
                status.log("Opened ${outcome.label}")
                tts.speakAndWait("Opening ${outcome.label}.")
                TurnResult.ContinueListening
            }
            LaunchOutcome.NotFound -> {
                status.log("No installed app matches: $name")
                tts.speakAndWait("I couldn't find $name.")
                TurnResult.ContinueListening
            }
            LaunchOutcome.Blocked -> {
                status.log("Android blocked starting $name from the background")
                tts.speakAndWait("Android blocked that. Enable Jarvis in Accessibility settings.")
                TurnResult.ContinueListening
            }
        }
    }

    private suspend fun global(label: String, action: () -> Boolean): TurnResult {
        status.setState(AssistantState.EXECUTING)
        if (keyguard.isSecurelyLocked()) {
            tts.speakAndWait("Unlock the phone first.")
            return TurnResult.ContinueListening
        }
        val service = hub.service
        if (service == null) {
            tts.speakAndWait("Enable Jarvis in Accessibility settings first.")
            return TurnResult.ContinueListening
        }
        val ok = action()
        status.log(if (ok) "Gesture $label" else "Gesture $label failed")
        tts.speakAndWait(if (ok) "Okay." else "That didn't work.")
        return TurnResult.ContinueListening
    }
}
