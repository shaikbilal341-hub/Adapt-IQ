package com.example.adaptiq.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.adaptiq.data.EnrolledSession
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*

@Composable
fun MainDashboardScreen(
    session: EnrolledSession?,
    uploadStatus: String,
    onConductSession: () -> Unit,
    onPreviousSessions: () -> Unit,
    onAvailableActions: () -> Unit,
    onRepeat: (() -> Unit)? = null
) {
    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader("Participant workspace", "AdaptIQ research")
        AdaptIQSurfaceCard {
            Text(session?.experiment?.name ?: "New session", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            Text(session?.experiment?.instructions?.ifBlank { "Follow the activities in order." }
                ?: "Enter your details to open the activity list.",
                color = TextSecondary)
            if (session != null) {
                Spacer(Modifier.height(16.dp))
                Text(session.progressLabel())
                AdaptIQProgressIndicator((session.completed.size + session.skipped.orEmpty().size).toFloat() / session.experiment.activities.size)
                Spacer(Modifier.height(8.dp))
                Text(session.participantId, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Text("Recording paused · $uploadStatus", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(20.dp))
            AdaptIQPrimaryButton(
                text = when { session == null -> "Enter your details"; session.nextActivity == null -> "View results"; else -> "Continue session" },
                onClick = onConductSession
            )
        }
        if (onRepeat != null) {
            AdaptIQOutlinedButton(text = "Start another session with this ID", onClick = onRepeat)
        }
        AdaptIQOutlinedButton(text = "Session history", onClick = onPreviousSessions)
        AdaptIQOutlinedButton(text = "Study settings and connection", onClick = onAvailableActions)
    }
}
