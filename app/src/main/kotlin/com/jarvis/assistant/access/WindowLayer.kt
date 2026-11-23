package com.jarvis.assistant.access

import android.view.accessibility.AccessibilityNodeInfo

/** One accessibility window, top-most first. Overlay ads live in their own layer. */
internal data class WindowLayer(
    val packageName: String,
    val overlay: Boolean,
    val focused: Boolean,
    val root: AccessibilityNodeInfo,
)
