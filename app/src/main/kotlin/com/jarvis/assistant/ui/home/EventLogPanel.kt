package com.jarvis.assistant.ui.home

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import com.jarvis.assistant.ui.theme.JarvisColors

@Composable
fun EventLogPanel(events: List<String>, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, JarvisColors.Hairline)
            .padding(12.dp),
    ) {
        if (events.isEmpty()) {
            item {
                Text("No events yet.", style = MaterialTheme.typography.labelSmall)
            }
        } else {
            items(events) { line ->
                Text(line, style = MaterialTheme.typography.labelSmall, color = JarvisColors.Ivory)
            }
        }
    }
}
