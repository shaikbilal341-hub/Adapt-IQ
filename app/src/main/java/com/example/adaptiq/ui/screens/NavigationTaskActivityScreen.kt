package com.example.adaptiq.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun NavigationTaskActivityScreen(
    onLogEvent: (
        expectedAction: String,
        detectedAction: String,
        result: String,
        attemptId: Int,
        durationMs: Long,
        touchInfo: String
    ) -> Unit,
    onActivityCompleted: () -> Unit,
    onBack: () -> Unit
) {
    val totalTrials = LocalResearchProtocol.current.trials ?: 3
    val targetDestinations = listOf("Settings", "Help", "Profile")
    var currentTrial by remember { mutableIntStateOf(1) }
    var isPractice by remember { mutableStateOf(true) }
    val transitionScope = key(currentTrial, isPractice) { rememberCoroutineScope() }
    var advancing by remember(currentTrial, isPractice) { mutableStateOf(false) }
    val protocol = LocalResearchProtocol.current
    LaunchedEffect(currentTrial, isPractice) { if (!isPractice) protocol.onTrialChanged(currentTrial) }
    var isCompleted by remember { mutableStateOf(false) }
    var currentScreen by remember { mutableStateOf("Home") }
    var trialStartTime by remember { mutableLongStateOf(0L) }
    var feedbackText by remember { mutableStateOf("") }

    val currentGoal = targetDestinations[(currentTrial - 1) % targetDestinations.size]

    fun checkNavigation(navigatedTo: String, goal: String) {
        if (advancing) return
        val duration = if (trialStartTime > 0) android.os.SystemClock.elapsedRealtime() - trialStartTime else 0L
        val success = navigatedTo == goal

        feedbackText = if (success) "✓ Goal reached ($currentGoal)!" else "Navigated to $navigatedTo. Keep searching."

        if (!isPractice) {
            onLogEvent(
                "navigate_to_$goal",
                "navigated_$navigatedTo",
                if (success) "successful" else "incorrect",
                currentTrial,
                duration,
                "screen=$navigatedTo"
            )
        }

        if (success) {
            advancing = true
            transitionScope.launch {
                if (currentTrial < totalTrials) delay(220)
                if (currentTrial < totalTrials) {
                    currentTrial++
                    currentScreen = "Home"
                    feedbackText = "Goal: Open '${targetDestinations[(currentTrial - 1) % targetDestinations.size]}'"
                } else {
                    isCompleted = true
                }
            }
        }
    }

    LaunchedEffect(currentTrial, isPractice) {
        if (!isPractice) {
            trialStartTime = android.os.SystemClock.elapsedRealtime()
            currentScreen = "Home"
            feedbackText = "Goal: Open '$currentGoal'"
        }
    }

    if (!isPractice && isCompleted) {
        LaunchedEffect(Unit) { onActivityCompleted() }
        return
    }

    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader(
            title = "Navigation Task",
            subtitle = "Navigate through the simulated app interface to reach the target screen."
        )

        PracticeHeader(
            isPractice = isPractice,
            onStartOfficialCollection = {
                isPractice = false
                currentTrial = 1
                isCompleted = false
                currentScreen = "Home"
                feedbackText = "Goal: Open '$currentGoal'"
            }
        )

        if (!isCompleted) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Trial $currentTrial of $totalTrials",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Goal: '$currentGoal'",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = AccentTeal
                    )
                }

                AdaptIQProgressIndicator(
                    progress = currentTrial.toFloat() / totalTrials.toFloat()
                )
            }

            AdaptIQSurfaceCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 230.dp),
                containerColor = SurfaceElevatedVariant,
                borderColor = BorderSubtle
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Simulated Header Bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceElevated, shape = RoundedCornerShape(10.dp))
                            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Simulated Interface • Screen: $currentScreen",
                            color = AccentTeal,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    val sections = mapOf("Account" to listOf("Profile", "Settings"),
                        "Support" to listOf("Help", "Contact"))
                    val choices = if (currentScreen == "Home") sections.keys.toList()
                        else sections[currentScreen].orEmpty()
                    choices.forEach { destination ->
                        AdaptIQSecondaryButton(destination, onClick = {
                            currentScreen = destination
                            if (destination in sections) {
                                if (!isPractice) onLogEvent("navigate_to_$currentGoal", "open_section", "step",
                                    currentTrial, android.os.SystemClock.elapsedRealtime() - trialStartTime, "section=$destination")
                            } else checkNavigation(destination, currentGoal)
                        }, modifier = Modifier.fillMaxWidth(), enabled = !advancing)
                    }
                    if (currentScreen != "Home") {
                        AdaptIQOutlinedButton("Back one screen", {
                            currentScreen = sections.entries.firstOrNull { currentScreen in it.value }?.key ?: "Home"
                        }, enabled = !advancing)
                    }
                }
            }

            if (feedbackText.isNotBlank()) {
                AdaptIQSurfaceCard(
                    borderColor = if (feedbackText.startsWith("✓")) StatusSuccess.copy(alpha = 0.5f) else BorderSubtle,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = feedbackText,
                        color = if (feedbackText.startsWith("✓")) StatusSuccess else TextPrimary,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            AdaptIQSurfaceCard(
                borderColor = StatusSuccess.copy(alpha = 0.5f)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "✓ Navigation Task Completed!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = StatusSuccess
                    )
                    Text(
                        text = "All $totalTrials navigation goals achieved successfully.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text("Practice complete. Choose Start recorded trial above to continue.")
        }

        AdaptIQOutlinedButton(
            text = "Back",
            onClick = onBack
        )
    }
}
