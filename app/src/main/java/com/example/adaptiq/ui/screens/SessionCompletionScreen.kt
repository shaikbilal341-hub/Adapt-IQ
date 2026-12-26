package com.example.adaptiq.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.adaptiq.data.EnrolledSession
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*
import java.io.File

@Composable
fun SessionCompletionScreen(
    session: EnrolledSession,
    uploadStatus: String,
    csvFile: File?,
    onExportCsv: (File) -> Unit,
    onReturnToDashboard: () -> Unit
) {
    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader("Session complete", session.experiment.name)
        AdaptIQSurfaceCard {
            Text(session.progressLabel(), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            Text("Protocol version ${session.experiment.version}", color = TextSecondary)
            Text(session.participantId, style = MaterialTheme.typography.bodySmall)
            Text(session.sessionId, style = MaterialTheme.typography.bodySmall)
        }
        AdaptIQSurfaceCard {
            Text("Data transfer", style = MaterialTheme.typography.titleMedium)
            Text(uploadStatus)
            Spacer(Modifier.height(12.dp))
            if (csvFile != null) AdaptIQOutlinedButton(text = "Share local CSV", onClick = { onExportCsv(csvFile) })
        }
        AdaptIQPrimaryButton(text = "Back to dashboard", onClick = onReturnToDashboard)
    }
}
