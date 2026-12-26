package com.example.adaptiq.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*

@Composable
fun TapPrecisionActivityScreen(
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
    val totalTrials = LocalResearchProtocol.current.trials ?: 5
    var currentTrial by remember { mutableIntStateOf(1) }
    var isPractice by remember { mutableStateOf(true) }
    val protocol = LocalResearchProtocol.current
    LaunchedEffect(currentTrial, isPractice) { if (!isPractice) protocol.onTrialChanged(currentTrial) }
    var isCompleted by remember { mutableStateOf(false) }
    var trialStartTime by remember { mutableLongStateOf(0L) }
    var feedbackText by remember { mutableStateOf<String?>(null) }

    // Target configuration (deterministic random positions/sizes for validity)
    val targetSizes = listOf(64.dp, 48.dp, 36.dp, 56.dp, 40.dp)
    val currentSize = targetSizes[(currentTrial - 1) % targetSizes.size]

    val xOffsets = listOf(0.2f, 0.7f, 0.4f, 0.8f, 0.3f)
    val yOffsets = listOf(0.3f, 0.6f, 0.8f, 0.4f, 0.5f)
    val currentX = xOffsets[(currentTrial - 1) % xOffsets.size]
    val currentY = yOffsets[(currentTrial - 1) % yOffsets.size]

    LaunchedEffect(currentTrial, isPractice) {
        trialStartTime = android.os.SystemClock.elapsedRealtime()
    }

    if (!isPractice && isCompleted) {
        LaunchedEffect(Unit) { onActivityCompleted() }
        return
    }

    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader(
            title = "Tap Precision",
            subtitle = "Tap the circular targets as they appear on the screen."
        )

        PracticeHeader(
            isPractice = isPractice,
            onStartOfficialCollection = {
                isPractice = false
                currentTrial = 1
                isCompleted = false
                feedbackText = null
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
                        text = "${(currentTrial.toFloat() / totalTrials.toFloat() * 100).toInt()}%",
                        style = MaterialTheme.typography.labelLarge,
                        color = AccentTeal,
                        fontWeight = FontWeight.Bold
                    )
                }

                AdaptIQProgressIndicator(
                    progress = currentTrial.toFloat() / totalTrials.toFloat()
                )
            }

            // Interactive Target Box Area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(244.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceElevatedVariant)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    contentAlignment = Alignment.TopStart
                ) {
                    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                    val xFraction = if (rtl) 1f - currentX else currentX
                    fun register(hit: Boolean, detail: String) {
                        val duration = (android.os.SystemClock.elapsedRealtime() - trialStartTime).coerceAtLeast(0L)
                        feedbackText = if (hit) "Target hit · ${duration} ms" else "Missed · try the same circle again"
                        if (!isPractice) onLogEvent("tap", if (hit) "tap" else "miss", if (hit) "successful" else "incorrect",
                            currentTrial, duration, "size_dp=${currentSize.value},x_ratio=$xFraction,y_ratio=$currentY,$detail")
                        if (hit) {
                            if (currentTrial < totalTrials) currentTrial++ else isCompleted = true
                        }
                    }
                    Box(Modifier.fillMaxSize().semantics { contentDescription = "Tap area" }
                        .pointerInput(currentTrial, isPractice, rtl) {
                            detectTapGestures { pos ->
                                val diameter = currentSize.toPx()
                                val center = Offset((size.width - diameter) * xFraction + diameter / 2,
                                    (size.height - diameter) * currentY + diameter / 2)
                                val distance = (pos - center).getDistance()
                                register(distance <= diameter / 2, "input=touch,tap_x_norm=${pos.x / size.width}," +
                                    "tap_y_norm=${pos.y / size.height},error_radii=${2 * distance / diameter}")
                            }
                        })
                    Box(
                        modifier = Modifier
                            .offset(x = (maxWidth - currentSize) * currentX, y = (maxHeight - currentSize) * currentY)
                            .size(currentSize).semantics {
                                contentDescription = "Tap target"
                                onClick { register(true, "input=semantic"); true }
                            }
                            .clip(CircleShape)
                            .background(AccentTeal)
                            .border(2.dp, Color.White.copy(alpha = 0.8f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }
                }
            }

            feedbackText?.let {
                AdaptIQSurfaceCard(
                    borderColor = (if (it.startsWith("Missed")) StatusWarning else StatusSuccess).copy(alpha = 0.5f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = it,
                        color = if (it.startsWith("Missed")) StatusWarning else StatusSuccess,
                        fontWeight = FontWeight.Bold,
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
                        text = "✓ Tap Precision Completed!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = StatusSuccess
                    )
                    Text(
                        text = "You hit all $totalTrials practice targets.",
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
