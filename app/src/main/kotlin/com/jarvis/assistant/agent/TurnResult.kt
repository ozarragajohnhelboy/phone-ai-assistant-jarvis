package com.jarvis.assistant.agent

sealed interface TurnResult {
    /** The turn finished and the session may continue. */
    data object ContinueListening : TurnResult

    /** Nothing usable was heard; stay quiet and keep waiting. */
    data object NotUnderstood : TurnResult

    /** The user is done; return to wake-word listening. */
    data object EndSession : TurnResult

    /** Turn the microphone off completely. */
    data object StopListening : TurnResult
}

/** Where a spoken turn sits in the conversation. */
enum class TurnMode {
    /** First command after the wake word. */
    Command,

    /** Jarvis just asked whether there is anything else. */
    AnswerMore,

    /** Session stays open until the user says they are done. */
    Open,
}
