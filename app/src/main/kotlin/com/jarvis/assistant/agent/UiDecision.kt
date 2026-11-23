package com.jarvis.assistant.agent

/** One step chosen by the planner for the current screen. */
sealed interface UiDecision {
    data class Tap(val id: Int, val sensitive: Boolean, val say: String) : UiDecision
    data class Type(val id: Int, val text: String, val submit: Boolean) : UiDecision
    data class Scroll(val down: Boolean) : UiDecision
    data class OpenApp(val app: String) : UiDecision
    data object Back : UiDecision
    data object Home : UiDecision
    data object Wait : UiDecision
    data class Done(val say: String) : UiDecision
    data class Fail(val say: String) : UiDecision
}
