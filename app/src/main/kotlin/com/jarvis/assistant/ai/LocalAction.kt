package com.jarvis.assistant.ai

sealed interface LocalAction {
    data object Unheard : LocalAction
    data object StopListening : LocalAction
    data object Cancel : LocalAction
    data object Unlock : LocalAction
    data object GoHome : LocalAction
    data object GoBack : LocalAction
    data object PinRefused : LocalAction
    data object ReadScreen : LocalAction
    data class OpenApp(val name: String) : LocalAction
    data class Speak(val spoken: String) : LocalAction
    data class SetVolume(val move: VolumeMove) : LocalAction
    data class SetTorch(val on: Boolean) : LocalAction
    data class SetBrightness(val move: BrightnessMove) : LocalAction
    data class SetWifi(val on: Boolean?) : LocalAction
    data class SetBluetooth(val on: Boolean?) : LocalAction
    data class TapLabel(val label: String) : LocalAction
    data class ScrollScreen(val down: Boolean) : LocalAction
    data class DraftSms(val who: String, val body: String) : LocalAction
    data class DraftWhatsApp(val who: String, val body: String) : LocalAction
    data class DraftCall(val who: String) : LocalAction
}

enum class VolumeMove { Up, Down, Mute, Unmute, Max }

enum class BrightnessMove { Up, Down, Max, Min }
