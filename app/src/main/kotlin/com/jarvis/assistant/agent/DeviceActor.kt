package com.jarvis.assistant.agent

import com.jarvis.assistant.access.AccessibilityHub
import com.jarvis.assistant.access.JarvisAccessibilityService
import com.jarvis.assistant.access.KeyguardGate
import com.jarvis.assistant.access.KeyguardPrepare
import com.jarvis.assistant.ai.LocalAction
import com.jarvis.assistant.access.OverlayDismisser
import com.jarvis.assistant.apps.AppCloser
import com.jarvis.assistant.apps.AppLauncher
import com.jarvis.assistant.apps.LaunchOutcome
import com.jarvis.assistant.comms.ContactDirectory
import com.jarvis.assistant.comms.ContactLookup
import com.jarvis.assistant.comms.PhoneCaller
import com.jarvis.assistant.comms.SmsSender
import com.jarvis.assistant.comms.WhatsAppSender
import com.jarvis.assistant.core.AssistantState
import com.jarvis.assistant.core.JarvisStatus
import com.jarvis.assistant.device.BrightnessControl
import com.jarvis.assistant.device.RadioControl
import com.jarvis.assistant.device.TorchControl
import com.jarvis.assistant.device.PlaybackControl
import com.jarvis.assistant.device.VolumeControl
import com.jarvis.assistant.voice.TtsSpeaker
import javax.inject.Inject
import javax.inject.Singleton

/** Device actions. Never types a lock-screen PIN. Messages and calls wait for confirm. */
@Singleton
class DeviceActor @Inject constructor(
    private val keyguard: KeyguardGate,
    private val apps: AppLauncher,
    private val hub: AccessibilityHub,
    private val tts: TtsSpeaker,
    private val status: JarvisStatus,
    private val volume: VolumeControl,
    private val playback: PlaybackControl,
    private val closer: AppCloser,
    private val overlays: OverlayDismisser,
    private val torch: TorchControl,
    private val brightness: BrightnessControl,
    private val radios: RadioControl,
    private val contacts: ContactDirectory,
    private val sms: SmsSender,
    private val caller: PhoneCaller,
    private val whatsApp: WhatsAppSender,
    private val confirm: ConfirmGate,
    private val uiAgent: UiAgent,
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
            is LocalAction.CloseApp -> gatedSpeak { closer.close(action.name) }
            LocalAction.DismissAd -> gatedSpeak { overlays.dismiss() }
            LocalAction.PausePlayback -> speakOk(playback.pause())
            is LocalAction.SetVolume -> speakOk(volume.apply(action.move, action.percent, action.ring))
            is LocalAction.UiTask -> uiAgent.run(action.goal)
            is LocalAction.SetTorch -> speakOk(torch.apply(action.on))
            is LocalAction.SetBrightness -> speakOk(brightness.apply(action.move))
            is LocalAction.SetWifi ->
                if (action.on != null && keyguard.isSecurelyLocked()) locked()
                else speakOk(radios.wifi(action.on))
            is LocalAction.SetBluetooth ->
                if (action.on != null && keyguard.isSecurelyLocked()) locked()
                else speakOk(radios.bluetooth(action.on))
            LocalAction.ReadScreen -> readScreen()
            is LocalAction.TapLabel -> tapLabel(action.label)
            is LocalAction.ScrollScreen -> scroll(action.down)
            is LocalAction.DraftSms -> draftSms(action.who, action.body)
            is LocalAction.DraftWhatsApp -> draftWhatsApp(action.who, action.body)
            is LocalAction.DraftCall -> draftCall(action.who)
            else -> null
        }
    }

    suspend fun executeConfirmed(pending: PendingConfirm): TurnResult {
        status.setState(AssistantState.EXECUTING)
        if (pending !is PendingConfirm.Sms && keyguard.isSecurelyLocked()) {
            tts.speakAndWait("Unlock the phone first.")
            return TurnResult.ContinueListening
        }
        val spoken = when (pending) {
            is PendingConfirm.Sms -> sms.send(pending.number, pending.body)
            is PendingConfirm.WhatsApp -> whatsApp.send(pending.number, pending.body)
            is PendingConfirm.Call -> caller.call(pending.number)
            is PendingConfirm.Resume -> return pending.block()
        }
        status.log("Confirmed action done")
        tts.speakAndWait(spoken)
        return TurnResult.ContinueListening
    }

    private suspend fun draftSms(who: String, body: String): TurnResult {
        return when (val lookup = contacts.resolve(who)) {
            ContactLookup.NeedsPermission -> speakOk(
                "I need contacts permission. Open Jarvis and tap ARM LISTENER to grant it.",
            )
            ContactLookup.NotFound -> speakOk("I couldn't find $who in your contacts.")
            is ContactLookup.Match -> {
                confirm.offer(PendingConfirm.Sms(lookup.contact.name, lookup.contact.number, body))
                status.log("SMS waiting for confirm to ${lookup.contact.name}")
                tts.speakAndWait(confirm.current()?.spoken ?: "Say yes to send.")
                TurnResult.ContinueListening
            }
        }
    }

    private suspend fun draftWhatsApp(who: String, body: String): TurnResult {
        if (keyguard.isSecurelyLocked()) {
            tts.speakAndWait("Unlock the phone first.")
            return TurnResult.ContinueListening
        }
        return when (val lookup = contacts.resolve(who)) {
            ContactLookup.NeedsPermission -> speakOk(
                "I need contacts permission. Open Jarvis and tap ARM LISTENER to grant it.",
            )
            ContactLookup.NotFound -> speakOk("I couldn't find $who in your contacts.")
            is ContactLookup.Match -> {
                confirm.offer(PendingConfirm.WhatsApp(lookup.contact.name, lookup.contact.number, body))
                status.log("WhatsApp waiting for confirm to ${lookup.contact.name}")
                tts.speakAndWait(confirm.current()?.spoken ?: "Say yes to send.")
                TurnResult.ContinueListening
            }
        }
    }

    private suspend fun draftCall(who: String): TurnResult {
        if (keyguard.isSecurelyLocked()) {
            tts.speakAndWait("Unlock the phone first.")
            return TurnResult.ContinueListening
        }
        return when (val lookup = contacts.resolve(who)) {
            ContactLookup.NeedsPermission -> speakOk(
                "I need contacts permission. Open Jarvis and tap ARM LISTENER to grant it.",
            )
            ContactLookup.NotFound -> speakOk("I couldn't find $who in your contacts.")
            is ContactLookup.Match -> {
                confirm.offer(PendingConfirm.Call(lookup.contact.name, lookup.contact.number))
                status.log("Call waiting for confirm to ${lookup.contact.name}")
                tts.speakAndWait(confirm.current()?.spoken ?: "Say yes to call.")
                TurnResult.ContinueListening
            }
        }
    }

    private suspend fun readScreen(): TurnResult {
        if (keyguard.isSecurelyLocked()) {
            tts.speakAndWait("Unlock the phone first.")
            return TurnResult.ContinueListening
        }
        val service = hub.service
        if (service == null) {
            tts.speakAndWait("Enable Jarvis in Accessibility settings first.")
            return TurnResult.ContinueListening
        }
        status.setState(AssistantState.EXECUTING)
        val text = service.describeScreen()
        if (text.isBlank()) {
            tts.speakAndWait("I can't see anything on the screen.")
            return TurnResult.ContinueListening
        }
        val spoken = if (text.length > 280) text.take(280) else text
        status.log("Screen read")
        tts.speakAndWait(spoken)
        return TurnResult.ContinueListening
    }

    private suspend fun tapLabel(label: String): TurnResult {
        return ui("tap") { service -> service.tapByText(label) }
    }

    private suspend fun scroll(down: Boolean): TurnResult {
        return ui("scroll") { service -> service.scrollScreen(down) }
    }

    private suspend fun locked(): TurnResult {
        tts.speakAndWait("Unlock the phone first.")
        return TurnResult.ContinueListening
    }

    private suspend fun ui(
        label: String,
        action: suspend (JarvisAccessibilityService) -> Boolean,
    ): TurnResult {
        status.setState(AssistantState.EXECUTING)
        when (keyguard.prepareForControl()) {
            KeyguardPrepare.NeedsUserUnlock -> {
                tts.speakAndWait("Unlock the phone first.")
                return TurnResult.ContinueListening
            }
            KeyguardPrepare.NeedsAccessibility -> {
                tts.speakAndWait("Enable Jarvis in Accessibility settings first.")
                return TurnResult.ContinueListening
            }
            KeyguardPrepare.SwipeFailed -> {
                tts.speakAndWait("I couldn't swipe the lock screen.")
                return TurnResult.ContinueListening
            }
            KeyguardPrepare.Ready -> Unit
        }
        val service = hub.service
        if (service == null) {
            tts.speakAndWait("Enable Jarvis in Accessibility settings first.")
            return TurnResult.ContinueListening
        }
        val ok = action(service)
        status.log(if (ok) "Gesture $label" else "Gesture $label failed")
        tts.speakAndWait(if (ok) "Okay." else "I couldn't find that on the screen.")
        return TurnResult.ContinueListening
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

    private suspend fun gatedSpeak(block: suspend () -> String): TurnResult {
        status.setState(AssistantState.EXECUTING)
        when (keyguard.prepareForControl()) {
            KeyguardPrepare.NeedsUserUnlock -> return locked()
            KeyguardPrepare.NeedsAccessibility -> {
                tts.speakAndWait("Enable Jarvis in Accessibility settings first.")
                return TurnResult.ContinueListening
            }
            KeyguardPrepare.SwipeFailed -> {
                tts.speakAndWait("I couldn't swipe the lock screen.")
                return TurnResult.ContinueListening
            }
            KeyguardPrepare.Ready -> Unit
        }
        return speakOk(block())
    }

    private suspend fun speakOk(spoken: String): TurnResult {
        status.setState(AssistantState.EXECUTING)
        tts.speakAndWait(spoken)
        return TurnResult.ContinueListening
    }
}
