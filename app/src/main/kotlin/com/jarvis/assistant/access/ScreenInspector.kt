package com.jarvis.assistant.access

import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

/** Walks the active window for spoken labels, tappable targets, and agent snapshots. */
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

    fun snapshot(root: AccessibilityNodeInfo): ScreenSnapshot =
        snapshot(listOf(WindowLayer(root.packageName?.toString().orEmpty(), false, true, root)))

    fun snapshot(layers: List<WindowLayer>): ScreenSnapshot {
        val nodes = ArrayList<UiNode>()
        var scrollable = false
        val overlayPkgs = LinkedHashSet<String>()
        val screenBottom = screenBottom(layers)
        for (layer in layers) {
            if (layer.overlay) overlayPkgs += layer.packageName
            walk(layer.root, 0) { node ->
                if (node.isScrollable) scrollable = true
                if (!isUseful(node, layer.overlay)) return@walk true
                val bounds = boundsOf(node)
                val hint = node.hintText?.toString()?.trim().orEmpty()
                val viewId = node.viewIdResourceName.orEmpty()
                val label = labelOf(node, layer.overlay)
                val band = FieldKind.band(bounds.top, screenBottom)
                val kind = FieldKind.of(label, hint, viewId, band, node.isEditable)
                if (!keepForSnapshot(nodes.size, node.isEditable, kind)) return@walk true
                nodes += UiNode(
                    index = nodes.size,
                    label = label,
                    clickable = node.isClickable || hasClickableAncestor(node),
                    editable = node.isEditable,
                    focused = node.isFocused,
                    selected = node.isSelected,
                    draft = holdsDraft(node),
                    overlay = layer.overlay,
                    hint = hint,
                    kind = kind,
                    band = band,
                )
                nodes.size < MAX_AGENT_NODES
            }
            if (nodes.size >= MAX_AGENT_NODES) break
        }
        val focusedPkg = layers.firstOrNull { it.focused }?.packageName
            ?: layers.firstOrNull { !it.overlay }?.packageName
            ?: layers.firstOrNull()?.packageName.orEmpty()
        return ScreenSnapshot(focusedPkg, nodes, scrollable, overlayPkgs.toList())
    }

    /**
     * Runs [block] on the node at [index] when its label still matches the
     * snapshot. Returns false when the screen changed underneath the plan.
     */
    fun withNode(
        root: AccessibilityNodeInfo,
        index: Int,
        label: String,
        block: (AccessibilityNodeInfo) -> Unit,
    ): Boolean = withNode(
        listOf(WindowLayer(root.packageName?.toString().orEmpty(), false, true, root)),
        index,
        label,
        block,
    )

    fun withNode(
        layers: List<WindowLayer>,
        index: Int,
        label: String,
        block: (AccessibilityNodeInfo) -> Unit,
    ): Boolean {
        var count = 0
        var ran = false
        for (layer in layers) {
            val keep = walk(layer.root, 0) { node ->
                if (!isUseful(node, layer.overlay)) return@walk true
                val bounds = boundsOf(node)
                val hint = node.hintText?.toString()?.trim().orEmpty()
                val viewId = node.viewIdResourceName.orEmpty()
                val label = labelOf(node, layer.overlay)
                val band = FieldKind.band(bounds.top, screenBottom(layers))
                val kind = FieldKind.of(label, hint, viewId, band, node.isEditable)
                if (!keepForSnapshot(count, node.isEditable, kind)) return@walk true
                if (count == index) {
                    if (labelOf(node, layer.overlay) == label) {
                        block(node)
                        ran = true
                    }
                    return@walk false
                }
                count++
                count <= index
            }
            if (!keep || ran) break
        }
        return ran
    }

    /** Clicks the node or the nearest clickable ancestor. */
    fun click(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < MAX_ANCESTORS) {
            if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            cur = cur.parent
            depth++
        }
        return false
    }

    /** Sets text on an editable node, optionally pressing the keyboard action key. */
    fun setText(node: AccessibilityNodeInfo, text: String, submit: Boolean): Boolean {
        if (!node.isEditable) return false
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok && submit && Build.VERSION.SDK_INT >= 30) {
            node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return ok
    }

    fun boundsOf(node: AccessibilityNodeInfo): Rect = Rect().also { node.getBoundsInScreen(it) }

    private fun screenBottom(layers: List<WindowLayer>): Int {
        val rect = Rect()
        var bottom = 0
        for (layer in layers) {
            layer.root.getBoundsInScreen(rect)
            if (rect.bottom > bottom) bottom = rect.bottom
        }
        return bottom.coerceAtLeast(1)
    }

    private fun holdsDraft(node: AccessibilityNodeInfo): Boolean {
        if (!node.isEditable) return false
        val text = node.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return false
        val hint = node.hintText?.toString()?.trim().orEmpty()
        if (text == hint) return false
        if (node.isMultiLine && text.length > 8) return true
        if ("http" in text.lowercase() || text.length > 40) return true
        return false
    }

    private fun keepForSnapshot(count: Int, editable: Boolean, kind: String): Boolean {
        if (count < MAX_AGENT_NODES - INPUT_RESERVE) return true
        if (count >= MAX_AGENT_NODES) return false
        return editable || kind == FieldKind.SEARCH || kind == FieldKind.COMPOSE
    }

    private fun isUseful(node: AccessibilityNodeInfo, overlay: Boolean = false): Boolean {
        if (node.isPassword) return false
        if (!node.isVisibleToUser) return false
        if (node.isEditable) return true
        if (labelOf(node, overlay).isNotBlank()) return true
        if (!overlay || !node.isClickable) return false
        val id = node.viewIdResourceName.orEmpty()
        if (DismissLabels.idLooksLikeDismiss(id)) return true
        val bounds = boundsOf(node)
        return bounds.top < 400 && bounds.width() in 24..220 && bounds.height() in 24..220
    }

    private fun hasClickableAncestor(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node.parent
        var depth = 0
        while (cur != null && depth < MAX_ANCESTORS) {
            if (cur.isClickable) return true
            cur = cur.parent
            depth++
        }
        return false
    }

    private fun labelOf(node: AccessibilityNodeInfo, overlay: Boolean = false): String {
        val text = node.text?.toString()?.trim().orEmpty()
        if (text.isNotBlank()) return text.take(80)
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (desc.isNotBlank()) return desc.take(80)
        val hint = node.hintText?.toString()?.trim().orEmpty()
        if (hint.isNotBlank()) return hint.take(80)
        val id = node.viewIdResourceName?.substringAfterLast('/')?.replace('_', ' ').orEmpty()
        if (id.isNotBlank()) return id.take(80)
        if (overlay && node.isClickable) return "unlabeled button"
        return ""
    }

    private fun walk(
        node: AccessibilityNodeInfo,
        depth: Int,
        visit: (AccessibilityNodeInfo) -> Boolean,
    ): Boolean {
        if (depth > MAX_DEPTH) return true
        if (!visit(node)) return false
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val keepGoing = try {
                walk(child, depth + 1, visit)
            } finally {
                if (Build.VERSION.SDK_INT < 33) child.recycle()
            }
            if (!keepGoing) return false
        }
        return true
    }

    private const val MAX_DEPTH = 24
    private const val MAX_LABELS = 28
    private const val MAX_AGENT_NODES = 80
    private const val INPUT_RESERVE = 10
    private const val MAX_ANCESTORS = 8
}
