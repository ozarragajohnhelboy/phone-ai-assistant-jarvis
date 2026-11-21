package com.jarvis.assistant.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.R
import com.jarvis.assistant.core.AssistantState
import com.jarvis.assistant.core.StatusSnapshot
import com.jarvis.assistant.access.AccessibilitySettings
import com.jarvis.assistant.platform.BatteryExemption
import com.jarvis.assistant.platform.FeaturePermissions
import com.jarvis.assistant.platform.MicPermissions
import com.jarvis.assistant.ui.theme.JarvisColors

@Composable
fun HomeScreen(
    snapshot: StatusSnapshot,
    onLog: (String) -> Unit = {},
    onArm: () -> Unit = {},
    onStop: () -> Unit = {},
) {
    val context = LocalContext.current
    val running = snapshot.state != AssistantState.STOPPED && snapshot.state != AssistantState.ERROR

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        if (MicPermissions.missing(context).isEmpty()) onArm()
    }

    fun startListening() {
        val needed = (MicPermissions.missing(context) + FeaturePermissions.missing(context))
            .distinct()
            .toTypedArray()
        if (needed.isEmpty()) onArm() else permissionLauncher.launch(needed)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(JarvisColors.Void)
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 24.dp),
    ) {
        Text("JARVIS", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(28.dp))

        StatusBlock(snapshot)
        Spacer(Modifier.height(20.dp))

        Text("INPUT", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        InputLevelBar(snapshot.inputLevel)
        Text(
            "rms  ${"%.3f".format(snapshot.inputLevel)}",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(24.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (running) {
                Button(
                    onClick = onStop,
                    shape = CutCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisColors.Tungsten,
                        contentColor = JarvisColors.Void,
                    ),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_stop),
                        contentDescription = "Stop listening",
                        modifier = Modifier.size(16.dp),
                        tint = JarvisColors.Void,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("STOP")
                }
            } else {
                Button(
                    onClick = ::startListening,
                    shape = CutCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisColors.Tungsten,
                        contentColor = JarvisColors.Void,
                    ),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_mic),
                        contentDescription = "Start listening",
                        modifier = Modifier.size(16.dp),
                        tint = JarvisColors.Void,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("ARM LISTENER")
                }
            }
            OutlinedButton(
                onClick = { onLog(BatteryExemption.request(context)) },
                shape = RectangleShape,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = JarvisColors.Ivory),
            ) {
                Icon(
                    painterResource(R.drawable.ic_power),
                    contentDescription = "Unrestrict battery",
                    modifier = Modifier.size(16.dp),
                    tint = JarvisColors.Ivory,
                )
                Spacer(Modifier.width(8.dp))
                Text("BATTERY")
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { onLog(AccessibilitySettings.open(context)) },
                shape = RectangleShape,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = JarvisColors.Ivory),
            ) {
                Icon(
                    painterResource(R.drawable.ic_access),
                    contentDescription = "Open Accessibility settings",
                    modifier = Modifier.size(16.dp),
                    tint = JarvisColors.Ivory,
                )
                Spacer(Modifier.width(8.dp))
                Text("ACCESS")
            }
        }

        Spacer(Modifier.height(28.dp))
        Text("EVENT LOG", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        EventLogPanel(snapshot.events, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun StatusBlock(snapshot: StatusSnapshot) {
    val accent = when (snapshot.state) {
        AssistantState.LISTENING -> JarvisColors.Live
        AssistantState.WAKE_WORD_DETECTED,
        AssistantState.RECORDING,
        AssistantState.PROCESSING,
        AssistantState.EXECUTING,
        AssistantState.RESPONDING,
        -> JarvisColors.Tungsten
        AssistantState.ERROR -> JarvisColors.Alert
        AssistantState.STOPPED -> JarvisColors.Mute
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, JarvisColors.Hairline)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(8.dp)) {
                drawCircle(accent)
            }
            Spacer(Modifier.width(10.dp))
            Text(snapshot.state.name.replace('_', ' '), style = MaterialTheme.typography.bodyMedium)
        }
        Text("ENGINE  ${snapshot.engineName}", style = MaterialTheme.typography.labelSmall)
        Text("DETECTIONS  ${snapshot.detections}", style = MaterialTheme.typography.labelSmall)
        Text(
            if (snapshot.hasAccessibility) "ACCESS  ON" else "ACCESS  OFF",
            style = MaterialTheme.typography.labelSmall,
            color = if (snapshot.hasAccessibility) JarvisColors.Live else JarvisColors.Mute,
        )
        if (snapshot.lastHeard.isNotBlank()) {
            Text("HEARD  ${snapshot.lastHeard}", style = MaterialTheme.typography.labelSmall)
        }
        Text(hintFor(snapshot), style = MaterialTheme.typography.labelSmall)
    }
}

private fun hintFor(snapshot: StatusSnapshot): String = when {
    !snapshot.hasApiKey -> "Add OPENAI_API_KEY to secrets.properties, then rebuild."
    !snapshot.hasAccessibility -> "Tap ACCESS and enable Jarvis, then say open Chrome."
    snapshot.engineName.contains("Energy", ignoreCase = true) ->
        "Debug trigger: clap, then speak your command."
    snapshot.state == AssistantState.STOPPED ->
        "Tap ARM LISTENER to start. Jarvis then goes to the background."
    else -> "Say Hey Jarvis, then a command. Text and calls wait for a yes."
}
