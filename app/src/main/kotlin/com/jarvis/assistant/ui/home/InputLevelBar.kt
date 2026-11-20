package com.jarvis.assistant.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisColors
import kotlin.math.min

/** Hairline VU meter. Fills left-to-right from microphone RMS. */
@Composable
fun InputLevelBar(level: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxWidth().height(18.dp)) {
        val ticks = 32
        val gap = 3f
        val tickWidth = (size.width - gap * (ticks - 1)) / ticks
        val filled = min(1f, level / 0.25f)
        val liveUntil = (ticks * filled).toInt()
        for (i in 0 until ticks) {
            val x = i * (tickWidth + gap)
            val color = when {
                i < liveUntil && filled > 0.85f -> JarvisColors.Alert
                i < liveUntil -> JarvisColors.Live
                else -> JarvisColors.Hairline
            }
            drawLine(
                color = color,
                start = Offset(x + tickWidth / 2f, 0f),
                end = Offset(x + tickWidth / 2f, size.height),
                strokeWidth = tickWidth,
            )
        }
    }
}
