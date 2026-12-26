package com.example.adaptiq.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import kotlin.math.sqrt
import kotlin.math.roundToInt

@Composable
fun DragAndDropActivityScreen(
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
    var feedbackText by remember { mutableStateOf("Move the tile marked “Drag Me” into the target box.") }

    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(currentTrial, isPractice) {
        if (!isPractice) {
            trialStartTime = android.os.SystemClock.elapsedRealtime()
            offsetX = 0f
            offsetY = 0f
        }
    }

    if (!isPractice && isCompleted) {
        LaunchedEffect(Unit) { onActivityCompleted() }
        return
    }

    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader(
            title = "Drag & Drop",
            subtitle = "Drag the object into the destination target box."
        )

        PracticeHeader(
            isPractice = isPractice,
            onStartOfficialCollection = {
                isPractice = false
                currentTrial = 1
                isCompleted = false
                offsetX = 0f
                offsetY = 0f
                feedbackText = "Drag the shape into the target box."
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

            BoxWithConstraints(
                Modifier.fillMaxWidth().height(256.dp).background(SurfaceElevatedVariant, RoundedCornerShape(18.dp))
                    .padding(12.dp)
            ) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                val tile = 60.dp
                val rangeX = with(density) { (maxWidth - tile).toPx().coerceAtLeast(0f) }
                val rangeY = with(density) { (maxHeight - tile).toPx().coerceAtLeast(0f) }
                val startX = if (currentTrial % 2 == 1) 0f else rangeX
                val goalX = rangeX - startX
                val tolerance = with(density) { 28.dp.toPx() }
                val over = kotlin.math.abs(startX + offsetX - goalX) <= tolerance &&
                    kotlin.math.abs(offsetY - rangeY) <= tolerance
                Box(Modifier.offset { IntOffset(goalX.roundToInt(), rangeY.roundToInt()) }.size(tile)
                    .border(3.dp, if (over) StatusSuccess else AccentBlue, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center) { Text("Drop", color = TextPrimary) }
                Box(Modifier.offset { IntOffset((startX + offsetX).roundToInt(), offsetY.roundToInt()) }.size(tile)
                    .background(AccentTeal, RoundedCornerShape(12.dp))
                    .pointerInput(currentTrial, isPractice, rangeX, rangeY) {
                        detectDragGestures(
                            onDragCancel = { offsetX = 0f; offsetY = 0f },
                            onDragEnd = {
                                if (!advancing) {
                                    val hit = kotlin.math.abs(startX + offsetX - goalX) <= tolerance &&
                                        kotlin.math.abs(offsetY - rangeY) <= tolerance
                                    if (!isPractice) onLogEvent("drag", "drag_drop", if (hit) "successful" else "incorrect",
                                        currentTrial, android.os.SystemClock.elapsedRealtime() - trialStartTime,
                                        "dx_px=${offsetX.toInt()},dy_px=${offsetY.toInt()}")
                                    feedbackText = if (hit) "Drop registered" else "Release the tile inside the outlined square."
                                    if (hit) {
                                        advancing = true
                                        if (currentTrial < totalTrials) currentTrial++ else isCompleted = true
                                    }
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        ) { change, drag ->
                            change.consume()
                            offsetX = ((startX + offsetX + drag.x).coerceIn(0f, rangeX) - startX)
                            offsetY = (offsetY + drag.y).coerceIn(0f, rangeY)
                        }
                    }, contentAlignment = Alignment.Center) { Text("Drag Me", color = BackgroundDark) }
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
                        text = "✓ Drag & Drop Completed!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = StatusSuccess
                    )
                    Text(
                        text = "All $totalTrials trials completed successfully.",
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
