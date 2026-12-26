package com.example.adaptiq.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun VisualSearchActivityScreen(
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
    val alphabet = listOf("O", "A", "V", "X", "M", "S", "W", "K", "Z")
    val targetSymbols = listOf("X", "A", "M")
    var currentTrial by remember { mutableIntStateOf(1) }
    var isPractice by remember { mutableStateOf(true) }
    val transitionScope = key(currentTrial, isPractice) { rememberCoroutineScope() }
    var advancing by remember(currentTrial, isPractice) { mutableStateOf(false) }
    val protocol = LocalResearchProtocol.current
    LaunchedEffect(currentTrial, isPractice) { if (!isPractice) protocol.onTrialChanged(currentTrial) }
    var isCompleted by remember { mutableStateOf(false) }
    var trialStartTime by remember { mutableLongStateOf(0L) }

    val symbols = remember(currentTrial) { alphabet.shuffled(kotlin.random.Random(319 + currentTrial)) }
    val currentTargetSymbol = targetSymbols.getOrElse((currentTrial - 1) % targetSymbols.size) {
        symbols[(currentTrial - 1) % symbols.size]
    }
    var feedbackText by remember { mutableStateOf("Find and tap the letter '$currentTargetSymbol' in the grid below.") }

    LaunchedEffect(currentTrial, isPractice) {
        if (!isPractice) {
            trialStartTime = android.os.SystemClock.elapsedRealtime()
            feedbackText = "Find and tap the letter '$currentTargetSymbol'."
        } else {
            feedbackText = "Find and tap the letter '$currentTargetSymbol' in the grid below."
        }
    }

    if (!isPractice && isCompleted) {
        LaunchedEffect(Unit) { onActivityCompleted() }
        return
    }

    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader(
            title = "Visual Search",
            subtitle = "Locate and tap the target symbol as quickly as possible."
        )

        PracticeHeader(
            isPractice = isPractice,
            onStartOfficialCollection = {
                isPractice = false
                currentTrial = 1
                isCompleted = false
                feedbackText = "Find and tap the letter '${targetSymbols.first()}'."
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
                        text = "Target: '$currentTargetSymbol'",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = AccentTeal
                    )
                }

                AdaptIQProgressIndicator(
                    progress = currentTrial.toFloat() / totalTrials.toFloat()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    
                    .background(SurfaceElevatedVariant, shape = RoundedCornerShape(20.dp))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  symbols.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { symbol ->
                        Box(
                            modifier = Modifier
                                .weight(1f).heightIn(min = 54.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceElevated)
                                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                                .clickable(enabled = !advancing) {
                                    val duration = if (trialStartTime > 0) android.os.SystemClock.elapsedRealtime() - trialStartTime else 0L
                                    val success = symbol == currentTargetSymbol

                                    feedbackText = if (success) "✓ Correct Symbol Found! (${duration}ms)" else "Incorrect symbol. Try again."

                                    if (!isPractice) {
                                        onLogEvent(
                                            "find_$currentTargetSymbol",
                                            "tapped_$symbol",
                                            if (success) "successful" else "incorrect",
                                            currentTrial,
                                            duration,
                                            "symbol=$symbol"
                                        )
                                    }

                                    if (success) {
                                        advancing = true
                                        transitionScope.launch {
                                            if (currentTrial < totalTrials) delay(220)
                                            if (currentTrial < totalTrials) {
                                                currentTrial++
                                            } else {
                                                isCompleted = true
                                            }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = symbol,
                                color = if (symbol == currentTargetSymbol && isPractice) AccentTeal else TextPrimary,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } }
                  }
                }
            }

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
        } else {
            AdaptIQSurfaceCard(
                borderColor = StatusSuccess.copy(alpha = 0.5f)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "✓ Visual Search Completed!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = StatusSuccess
                    )
                    Text(
                        text = "All $totalTrials visual search trials completed successfully.",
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
