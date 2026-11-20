package com.jarvis.assistant.core

import android.util.Log
import com.jarvis.assistant.BuildConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AssistantState {
    STOPPED, LISTENING, WAKE_WORD_DETECTED, RECORDING, PROCESSING, EXECUTING, RESPONDING, ERROR,
}

data class StatusSnapshot(
    val state: AssistantState = AssistantState.STOPPED,
    val engineName: String = "-",
    val detections: Int = 0,
    val inputLevel: Float = 0f,
    val hasApiKey: Boolean = false,
    val lastHeard: String = "",
    val hasAccessibility: Boolean = false,
    val events: List<String> = emptyList(),
)

/** Process-wide status shared between the foreground service and the UI. */
@Singleton
class JarvisStatus @Inject constructor() {

    private val _snapshot = MutableStateFlow(StatusSnapshot())
    val snapshot: StateFlow<StatusSnapshot> = _snapshot.asStateFlow()

    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm:ss", Locale.US) }

    fun setState(state: AssistantState) = _snapshot.update { it.copy(state = state) }

    fun setEngine(name: String) = _snapshot.update { it.copy(engineName = name) }

    fun recordDetection() = _snapshot.update { it.copy(detections = it.detections + 1) }

    fun setInputLevel(level: Float) = _snapshot.update { it.copy(inputLevel = level) }

    fun setHasApiKey(present: Boolean) = _snapshot.update { it.copy(hasApiKey = present) }

    fun setLastHeard(text: String) = _snapshot.update { it.copy(lastHeard = text) }

    fun setAccessibility(enabled: Boolean) = _snapshot.update { it.copy(hasAccessibility = enabled) }

    fun log(message: String) {
        if (BuildConfig.DEBUG) Log.i(TAG, message)
        val line = "${timeFormat.get()!!.format(Date())}  $message"
        _snapshot.update { it.copy(events = (listOf(line) + it.events).take(MAX_EVENTS)) }
    }

    private companion object {
        const val MAX_EVENTS = 200
        const val TAG = "JarvisEvent"
    }
}
