package com.jarvis.assistant.access

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** Walks the active window for spoken labels and tappable targets. */
internal object ScreenInspector {
    fun visibleTexts(root: AccessibilityNodeInfo): List<String> {
        val out = ArrayList<String>()
        walk(root, 0) { node ->
            val text = labelOf(node)
            if (text.isNotBlank()) out += text
            out.size < MAX_LABELS
        }
        return out.distinct()
    }

    fun findLabelBounds(root: AccessibilityNodeInfo, query: String): Rect? {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return null
        var bounds: Rect? = null
        walk(root, 0) { node ->
            val text = labelOf(node).lowercase()
            if (text.isBlank()) return@walk true
            val hit = text == needle || text.contains(needle)
            if (!hit) return@walk true
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.width() > 4 && rect.height() > 4) {
                bounds = rect
                return@walk false
            }
            true
        }
        return bounds
    }

    fun scroll(root: AccessibilityNodeInfo, down: Boolean): Boolean {
        val action = if (down) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        var ok = false
        walk(root, 0) { node ->
            if (!node.isScrollable) return@walk true
            ok = node.performAction(action)
            !ok
        }
        return ok
    }

    private fun labelOf(node: AccessibilityNodeInfo): String {
        val text = node.text?.toString()?.trim().orEmpty()
        if (text.isNotBlank()) return text.take(80)
        return node.contentDescription?.toString()?.trim().orEmpty().take(80)
    }

    private fun walk(
        node: AccessibilityNodeInfo,
        depth: Int,
        visit: (AccessibilityNodeInfo) -> Boolean,
    ) {
        if (depth > MAX_DEPTH) return
        if (!visit(node)) return
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                walk(child, depth + 1, visit)
            } finally {
                child.recycle()
            }
        }
    }

    private const val MAX_DEPTH = 18
    private const val MAX_LABELS = 28
}
