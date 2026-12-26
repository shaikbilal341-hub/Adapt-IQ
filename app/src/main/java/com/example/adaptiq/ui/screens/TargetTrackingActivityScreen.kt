package com.example.adaptiq.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.sin
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun TargetTrackingActivityScreen(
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
    val protocol = LocalResearchProtocol.current
    LaunchedEffect(currentTrial, isPractice) { if (!isPractice) protocol.onTrialChanged(currentTrial) }
    var isCompleted by remember { mutableStateOf(false) }
    var feedbackText by remember { mutableStateOf("Hold your finger on the moving target to track it.") }

    var bounds by remember { mutableStateOf(IntSize.Zero) }
    var target by remember { mutableStateOf(Offset.Zero) }
    var finger by remember(currentTrial, isPractice) { mutableStateOf<Offset?>(null) }
    var heldSince by remember(currentTrial, isPractice) { mutableLongStateOf(0L) }
    var samples by remember(currentTrial, isPractice) { mutableIntStateOf(0) }
    var hits by remember(currentTrial, isPractice) { mutableIntStateOf(0) }
    var distanceSum by remember(currentTrial, isPractice) { mutableFloatStateOf(0f) }
    val radiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { 30.dp.toPx() }
    LaunchedEffect(currentTrial, isPractice, bounds, isCompleted) {
        if (isCompleted || bounds == IntSize.Zero) return@LaunchedEffect
        val origin = withFrameNanos { it }
        while (true) {
            withFrameNanos { frame ->
                val seconds = (frame - origin) / 1_000_000_000.0
                target = Offset(
                    bounds.width * (0.5 + 0.32 * sin(seconds * 1.4)).toFloat(),
                    bounds.height * (0.5 + 0.25 * sin(seconds * 2.0)).toFloat()
                )
                finger?.let { position ->
                    val error = (position - target).getDistance()
                    samples++
                    distanceSum += error
                    if (error <= radiusPx) hits++
                }
            }
        }
    }

    if (!isPractice && isCompleted) {
        LaunchedEffect(Unit) { onActivityCompleted() }
        return
    }

    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader(
            title = "Target Tracking",
            subtitle = "Follow the moving dot for at least one second, then lift your finger."
        )

        PracticeHeader(
            isPractice = isPractice,
            onStartOfficialCollection = {
                isPractice = false
                currentTrial = 1
                isCompleted = false
                feedbackText = "Keep tracking the moving target..."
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
                        fontWeight = FontWeight.Bold,
                        color = AccentTeal
                    )
                }

                AdaptIQProgressIndicator(
                    progress = currentTrial.toFloat() / totalTrials.toFloat()
                )
            }

            Canvas(
                Modifier.fillMaxWidth().height(240.dp).semantics { contentDescription = "Tracking area" }.clip(RoundedCornerShape(20.dp))
                    .background(SurfaceElevatedVariant).onSizeChanged {
                        bounds = it
                        target = Offset(it.width / 2f, it.height / 2f)
                    }
                    .pointerInput(currentTrial, isPractice) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            heldSince = down.uptimeMillis
                            samples = 0
                            hits = 0
                            distanceSum = 0f
                            finger = down.position
                            var lastTime = heldSince
                            var released = false
                            do {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                lastTime = change.uptimeMillis
                                finger = change.position
                                change.consume()
                                released = !change.pressed
                            } while (!released)
                            finger = null
                            if (released && samples > 0) {
                                val duration = lastTime - heldSince
                                val hitPercent = 100 * hits / samples
                                val success = duration >= 1000 && hitPercent >= 60
                                if (!isPractice) onLogEvent("track", "target_tracking",
                                    if (success) "successful" else "incorrect", currentTrial, duration,
                                    "trajectory=v2,frames=$samples,on_target_pct=$hitPercent,mean_error_px=${(distanceSum / samples).toInt()},mean_error_radii=${distanceSum / samples / radiusPx}")
                                feedbackText = if (success) "Track complete · $hitPercent% on target" else "Follow the dot for one second. $hitPercent% on target."
                                if (success) {
                                    if (currentTrial < totalTrials) currentTrial++ else isCompleted = true
                                }
                            }
                        }
                    }
            ) {
                val visibleTarget = if (target == Offset.Zero) center else target
                finger?.let {
                    drawLine(Color.White.copy(alpha = 0.55f), it, visibleTarget, 2.dp.toPx())
                    drawCircle(if ((it - visibleTarget).getDistance() <= radiusPx) StatusSuccess else StatusWarning, 5.dp.toPx(), it)
                }
                drawCircle(AccentTeal.copy(alpha = 0.22f), radiusPx, visibleTarget)
                drawCircle(AccentTeal, radiusPx * 0.55f, visibleTarget)
                drawCircle(Color.White, radiusPx * 0.18f, visibleTarget)
            }

            AdaptIQSurfaceCard(
                borderColor = BorderSubtle,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = feedbackText,
                    color = TextPrimary,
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
                        text = "✓ Target Tracking Completed!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = StatusSuccess
                    )
                    Text(
                        text = "All $totalTrials tracking trials recorded successfully.",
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
