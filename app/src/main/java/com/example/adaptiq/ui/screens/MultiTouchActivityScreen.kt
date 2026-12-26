package com.example.adaptiq.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

@Composable
fun MultiTouchActivityScreen(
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
    var currentTrial by remember { mutableIntStateOf(1) }
    var isPractice by remember { mutableStateOf(true) }
    val transitionScope = key(currentTrial, isPractice) { rememberCoroutineScope() }
    var advancing by remember(currentTrial, isPractice) { mutableStateOf(false) }
    val protocol = LocalResearchProtocol.current
    LaunchedEffect(currentTrial, isPractice) { if (!isPractice) protocol.onTrialChanged(currentTrial) }
    var isCompleted by remember { mutableStateOf(false) }
    var trialStartTime by remember { mutableLongStateOf(0L) }
    var feedbackText by remember { mutableStateOf("Place two fingers on the box and pinch or spread.") }

    var scale by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(currentTrial, isPractice) {
        if (!isPractice) {
            trialStartTime = android.os.SystemClock.elapsedRealtime()
            scale = 1f
        }
    }

    if (!isPractice && isCompleted) {
        LaunchedEffect(Unit) { onActivityCompleted() }
        return
    }

    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader(
            title = "Multi-Touch",
            subtitle = "Perform a controlled two-finger pinch or spread gesture."
        )

        PracticeHeader(
            isPractice = isPractice,
            onStartOfficialCollection = {
                isPractice = false
                currentTrial = 1
                isCompleted = false
                scale = 1f
                feedbackText = "Perform pinch or spread gesture."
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
                        text = "Scale: ${String.format(Locale.US, "%.2f", scale)}x",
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
                    .height(280.dp).semantics { contentDescription = "Two-finger gesture area" }
                    .background(SurfaceElevatedVariant, shape = RoundedCornerShape(20.dp))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                    .pointerInput(currentTrial, isPractice) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false).consume()
                            var baseline = 0f
                            var recognized = false
                            do {
                                val contacts = awaitPointerEvent().changes
                                val active = contacts.filter { it.pressed }
                                contacts.forEach { it.consume() }
                                if (active.size == 2 && !recognized) {
                                    val distance = (active[0].position - active[1].position).getDistance()
                                    if (baseline <= 0f) baseline = distance
                                    if (baseline > 0f) scale = (distance / baseline).coerceIn(0.25f, 4f)
                                    if (abs(scale - 1f) >= 0.25f) {
                                        recognized = true
                                        val gesture = if (scale < 1f) "pinch" else "spread"
                                        feedbackText = "Registered $gesture. Lift both fingers."
                                        if (!isPractice) onLogEvent("multi_touch", gesture, "successful", currentTrial,
                                            android.os.SystemClock.elapsedRealtime() - trialStartTime, "scale=$scale")
                                    }
                                } else if (active.size != 2 && !recognized) { baseline = 0f; scale = 1f }
                            } while (active.isNotEmpty())
                            if (recognized) {
                                if (currentTrial < totalTrials) currentTrial++ else isCompleted = true
                                feedbackText = "Place two fingers and pinch or spread."
                            }
                            scale = 1f
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size((120 * scale).coerceIn(60f, 220f).dp)
                        .background(AccentTeal, shape = RoundedCornerShape(20.dp))
                        .border(2.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Pinch / Spread",
                        color = BackgroundDark,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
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
                        text = "✓ Multi-Touch Completed!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = StatusSuccess
                    )
                    Text(
                        text = "All $totalTrials multi-touch trials recorded successfully.",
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
