package com.example.adaptiq.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.adaptiq.ui.theme.*

data class ActivityProtocol(
    val practiceEnabled: Boolean = true,
    val trials: Int? = null,
    val durationSeconds: Int? = null,
    val onOfficialStart: () -> Unit = {},
    val difficulty: String? = null,
    val onTrialChanged: (Int) -> Unit = {}
)

val LocalResearchProtocol = staticCompositionLocalOf { ActivityProtocol() }

/** Multi-step tasks repeat the entire sequence once per assigned trial. */
@Composable
fun RepeatedResearchTask(onComplete: () -> Unit, content: @Composable (Int, () -> Unit) -> Unit) {
    val protocol = LocalResearchProtocol.current
    val count = protocol.trials ?: 1
    var trial by remember { mutableIntStateOf(1) }
    key(trial) {
        val effective = protocol.copy(
            practiceEnabled = trial == 1 && protocol.practiceEnabled,
            onOfficialStart = {
                if (trial == 1) protocol.onOfficialStart()
                protocol.onTrialChanged(trial)
            }
        )
        CompositionLocalProvider(LocalResearchProtocol provides effective) {
            content(trial) { if (trial < count) trial++ else onComplete() }
        }
    }
}

@Composable
fun PracticeHeader(
    isPractice: Boolean,
    onStartOfficialCollection: () -> Unit,
    modifier: Modifier = Modifier
) {
    val protocol = LocalResearchProtocol.current
    val begin by rememberUpdatedState(newValue = {
        protocol.onOfficialStart()
        onStartOfficialCollection()
    })
    if (isPractice && !protocol.practiceEnabled) {
        LaunchedEffect(Unit) { begin() }
        return
    }
    if (isPractice) {
        AdaptIQSurfaceCard(modifier = modifier, contentPadding = PaddingValues(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Practice round", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text("Try the task, then start your recorded trial.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                AdaptIQPrimaryButton(text = "Start recorded trial", onClick = { begin() }, height = 48.dp)
            }
        }
    } else {
        Text("Recorded trial", modifier = modifier, color = AccentTeal, style = MaterialTheme.typography.labelLarge)
    }
}
