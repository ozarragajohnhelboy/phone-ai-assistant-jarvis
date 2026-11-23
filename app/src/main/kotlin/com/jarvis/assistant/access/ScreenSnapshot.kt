package com.jarvis.assistant.access

/** One element the agent may act on, addressed by [index] within a single snapshot. */
data class UiNode(
    val index: Int,
    val label: String,
    val clickable: Boolean,
    val editable: Boolean,
    val focused: Boolean,
    val selected: Boolean,
    /** A multi-line input that already holds text the user wrote; never overwritten. */
    val draft: Boolean = false,
    /** True when this node is in a window above the focused app (ads, system popups). */
    val overlay: Boolean = false,
    val hint: String = "",
    /** "search", "compose", or empty. */
    val kind: String = "",
    /** "top", "mid", or "bottom" of the screen. */
    val band: String = "",
)

data class ScreenSnapshot(
    val packageName: String,
    val nodes: List<UiNode>,
    val scrollable: Boolean,
    val overlayPackages: List<String> = emptyList(),
) {
    fun nodeAt(index: Int): UiNode? = nodes.firstOrNull { it.index == index }

    /** Compact text for the planner. Password fields are never included. */
    fun render(): String = buildString {
        append("App: ").append(packageName).append('\n')
        if (overlayPackages.isNotEmpty()) {
            append("Overlay windows (dismiss these first): ")
            append(overlayPackages.joinToString()).append('\n')
        }
        append("Scrollable: ").append(if (scrollable) "yes" else "no").append('\n')
        for (n in nodes) {
            val kind = when {
                n.editable -> "input"
                n.clickable -> "tap"
                else -> "text"
            }
            append('[').append(n.index).append("] ").append(kind)
            append(" \"").append(n.label.replace('"', '\'')).append('"')
            if (n.kind.isNotEmpty()) append(' ').append(n.kind)
            if (n.band.isNotEmpty() && n.editable) append(' ').append(n.band)
            if (n.hint.isNotEmpty() && n.hint != n.label) append(" hint \"").append(n.hint.replace('"', '\'')).append('"')
            if (n.overlay) append(" overlay")
            if (n.draft) append(" (already contains the user's own draft; do not type here)")
            if (n.focused) append(" focused")
            if (n.selected) append(" selected")
            append('\n')
        }
    }
}
