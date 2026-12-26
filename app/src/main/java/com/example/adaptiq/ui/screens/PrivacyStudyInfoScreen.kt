package com.example.adaptiq.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*

@Composable
fun PrivacyStudyInfoScreen(onBack: () -> Unit) {
    val sections = listOf(
        "What the study measures" to "Researchers compare how adults and children hold and use a phone during assigned tasks. The standard session lets you choose the order of the activities.",
        "What is recorded" to "During official trials, the app records available motion and proximity sensors, timing, interactions and task outcomes. It links them to a study ID, age, optional gender, device model, Android version and installation ID.",
        "Who can see the data" to "The app keeps a local recording and sends completed sessions to the research server. Researchers with admin access can export the data. Anyone you share a CSV with can read it.",
        "Stopping or withdrawing" to "Use Back to stop an active task. To request withdrawal or deletion of uploaded records, give your study ID to the researcher who invited you.",
        "Under 18" to "A parent or guardian must give permission, and the participant must agree. Ask the researcher for the approved study information and their institution’s contact details."
    )
    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader("Study information", "Review these details before giving consent.")
        sections.forEach { (title, detail) ->
            AdaptIQSurfaceCard {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(detail, color = TextSecondary)
            }
        }
        AdaptIQOutlinedButton(text = "Back", onClick = onBack)
    }
}
