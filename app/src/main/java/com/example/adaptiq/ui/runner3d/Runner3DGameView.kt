package com.example.adaptiq.ui.runner3d

import android.app.Activity
import android.content.pm.ActivityInfo
import android.opengl.GLSurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.screens.GamingTrialResults
import com.example.adaptiq.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * 3D Temple Run–Style Endless Runner View (Activity 12).
 * Integrates the high-performance OpenGL ES 2.0 Renderer directly into Jetpack Compose.
 * Preserves 100% of Adapt-IQ's research data collection contracts, monotonic 30s timing, and telemetry.
 */
@Composable
fun Runner3DGameView(
    durationSeconds: Int,
    practiceEnabled: Boolean,
    difficulty: String,
    trialAttemptId: Int = 1,
    isPractice: Boolean,
    isGameRunning: Boolean,
    isGamePaused: Boolean = false,
    timeRemainingSeconds: Int,
    trialResults: GamingTrialResults?,
    onStartPractice: () -> Unit,
    onStartOfficialTrial: () -> Unit,
    onPauseResume: () -> Unit,
    onLogEvent: (expectedAction: String, detectedAction: String, result: String, attemptId: Int, durationMs: Long, touchInfo: String) -> Unit,
    onTrialFinished: (GamingTrialResults) -> Unit,
    onActivityCompleted: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    // Strict Portrait Lock during Temple Runner
    DisposableEffect(Unit) {
        val activity = context as? Activity
        val originalOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose {
            activity?.requestedOrientation = originalOrientation
        }
    }

    BackHandler {
        onBack()
    }

    var statusText by remember { mutableStateOf("Follow the coin trail") }
    var actionsCount by remember { mutableIntStateOf(0) }
    var totalLatencySum by remember { mutableLongStateOf(0L) }
    var latencyEventsCount by remember { mutableIntStateOf(0) }
    var showCollisionFlash by remember { mutableStateOf(false) }
    var hudTick by remember { mutableLongStateOf(0L) }


    // Initialize the OpenGL ES 3D Renderer
    val currentPractice by rememberUpdatedState(isPractice)
    val currentRunning by rememberUpdatedState(isGameRunning)
    val currentAttempt by rememberUpdatedState(trialAttemptId)
    val currentLogger by rememberUpdatedState(onLogEvent)
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val renderer = remember(difficulty) {
        Runner3DGLRenderer(
            difficulty = difficulty,
            resources = context.resources,
            onWarning = { obstacle, lead ->
                val attempt = currentAttempt
                main.post {
                    if (currentRunning && !currentPractice && attempt == currentAttempt)
                        currentLogger("watch_obstacle","cue_on","observed",attempt,-1L,
                            "id=${obstacle.obstacleId},lane=${obstacle.lane},type=${obstacle.type},active_ms=${obstacle.warningAtMs},lead_ms=${(lead*1000).toInt()}")
                }
            },
            onEventCollision = { obstacle ->
                val originatingAttempt = currentAttempt
                main.post {
                    if (originatingAttempt != currentAttempt) return@post
                statusText = when (obstacle.type) {
                    com.example.adaptiq.ui.screens.RunnerObstacleType.JUMP_HURDLE -> "Hit the log"
                    com.example.adaptiq.ui.screens.RunnerObstacleType.SLIDE_ARCH -> "Hit the arch"
                    com.example.adaptiq.ui.screens.RunnerObstacleType.DODGE_ROADBLOCK -> "Hit the barrier"
                }
                showCollisionFlash = true
                if (!currentPractice) {
                    currentLogger(
                        when (obstacle.type.name) {
                            "JUMP_HURDLE" -> "jump"
                            "SLIDE_ARCH" -> "slide"
                            else -> "dodge"
                        },
                        "collision",
                        "collision",
                        currentAttempt,
                        obstacle.reactionMs,
                        "obstacleId=${obstacle.obstacleId},type=${obstacle.type.name},lane=${obstacle.lane}"
                    )
                }
                }
            },
            onEventAvoided = { obstacle, latencyMs ->
                val originatingAttempt = currentAttempt
                main.post {
                    if (originatingAttempt != currentAttempt) return@post
                val actionName = if (obstacle.passedOutsideLane) "Clear lane" else when (obstacle.type.name) {
                    "JUMP_HURDLE" -> "Leaped over fallen log"
                    "SLIDE_ARCH" -> "Slid under stone arch"
                    else -> "Dodged idol monolith"
                }
                statusText = actionName

                if (latencyMs >= 0) {
                    totalLatencySum += latencyMs
                    latencyEventsCount++
                }

                if (!currentPractice) {
                    currentLogger(
                        when (obstacle.type.name) {
                            "JUMP_HURDLE" -> "jump"
                            "SLIDE_ARCH" -> "slide"
                            else -> "dodge"
                        },
                        if (obstacle.passedOutsideLane) "clear_lane" else when (obstacle.type.name) {
                            "JUMP_HURDLE" -> "jump"
                            "SLIDE_ARCH" -> "slide"
                            else -> "lane_change"
                        },
                        "successful",
                        currentAttempt,
                        latencyMs,
                        "obstacleId=${obstacle.obstacleId},type=${obstacle.type.name},lane=${obstacle.lane}"
                    )
                }
                }
            },
            onCoin = { id, lane ->
                val attempt = currentAttempt
                main.post {
                    if (!currentPractice && attempt == currentAttempt && currentRunning)
                        currentLogger("collect_coin","pickup","successful",attempt,-1L,"coin_id=$id,lane=$lane")
                }
            }
        )
    }

    DisposableEffect(main) { onDispose { main.removeCallbacksAndMessages(null) } }

    // Synchronize Renderer Lifecycle & Parameters
    LaunchedEffect(isGameRunning, isGamePaused, isPractice) {
        renderer.isRunning = isGameRunning
        renderer.isPaused = isGamePaused
        renderer.isPractice = isPractice
    }

    // Dynamic HUD update tick loop while game is actively running
    LaunchedEffect(isGameRunning, isGamePaused) {
        if (isGameRunning && !isGamePaused) {
            while (isGameRunning && !isGamePaused) {
                delay(80L)
                hudTick++
            }
        }
    }

    // Reset Trial when starting a run or new trial
    LaunchedEffect(isGameRunning, trialAttemptId) {
        if (isGameRunning) {
            renderer.resetTrial()
            actionsCount = 0
            totalLatencySum = 0L
            latencyEventsCount = 0
            showCollisionFlash = false
            statusText = "Follow the coin trail"
        }
    }

    // Handle Trial Completion when 30 seconds elapse
    LaunchedEffect(isGameRunning, timeRemainingSeconds) {
        if (!isGameRunning && timeRemainingSeconds == 0 && trialResults == null) {
            val avgLatency = if (latencyEventsCount > 0) totalLatencySum / latencyEventsCount else -1L
            onTrialFinished(
                GamingTrialResults(
                    gameMode = "Canopy Run",
                    durationSeconds = durationSeconds.toFloat(),
                    score = renderer.score,
                    encountersTotal = renderer.obstaclesEncountered,
                    avoidedTotal = renderer.obstaclesAvoided,
                    collisionsTotal = renderer.obstaclesCollided,
                    actionsCount = actionsCount,
                    averageLatencyMs = avgLatency,
                    extraMetricLabel = "Distance Run",
                    extraMetricValue = "${renderer.metersRun.toInt()} meters",
                    completionStatus = "COMPLETED", metrics = "coins=${renderer.coins}"
                )
            )
        }
    }

    // Auto-dismiss red collision flash
    LaunchedEffect(showCollisionFlash) {
        if (showCollisionFlash) {
            delay(280L)
            showCollisionFlash = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .pointerInput(isGameRunning, isGamePaused, trialAttemptId) {
                if (isGameRunning && !isGamePaused) {
                    var dragX = 0f
                    var dragY = 0f
                    var gestureHandled = false
                    val swipeThreshold = 18.dp.toPx()

                    detectDragGestures(
                        onDragStart = {
                            dragX = 0f
                            dragY = 0f
                            gestureHandled = false
                        },
                        onDragEnd = { gestureHandled = false },
                        onDragCancel = { gestureHandled = false },
                        onDrag = { _, dragAmount ->
                            if (!gestureHandled) {
                                dragX += dragAmount.x
                                dragY += dragAmount.y
                                val absX = abs(dragX)
                                val absY = abs(dragY)

                                val horizontal = absX >= swipeThreshold && absX > absY * 1.12f
                                val vertical = absY >= swipeThreshold && absY > absX * 1.12f
                                if (horizontal || vertical) {
                                    gestureHandled = true
                                    val action = if (horizontal) {
                                        if (dragX > 0) "swipe_right" else "swipe_left"
                                    } else if (dragY < 0) "jump" else "slide"
                                    val accepted = when (action) {
                                        "swipe_left" -> renderer.swipeLeft()
                                        "swipe_right" -> renderer.swipeRight()
                                        "jump" -> renderer.jump()
                                        else -> renderer.slide()
                                    }
                                    actionsCount++
                                    statusText = if (accepted) when(action) {
                                        "swipe_left" -> "Lane left"; "swipe_right" -> "Lane right"
                                        "jump" -> "Jump"; else -> "Slide"
                                    } else "Move unavailable"
                                    if (!isPractice) onLogEvent(action, if (accepted) action else "blocked",
                                        if (accepted) "successful" else "incorrect",trialAttemptId,-1L,"lane=${renderer.targetLane}")
                                }
                            }
                        }
                    )
                }
            }
    ) {
        // 1. OpenGL ES 2.0 Real-Time 3D Viewport
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(2)
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                }
            },
            update = { view ->
                view.renderMode = if (isGameRunning && !isGamePaused)
                    GLSurfaceView.RENDERMODE_CONTINUOUSLY else GLSurfaceView.RENDERMODE_WHEN_DIRTY
                if (!isGameRunning || isGamePaused) view.requestRender()
            },
            modifier = Modifier.fillMaxSize()
        )

        if (showCollisionFlash) {
            Box(Modifier.fillMaxSize().border(5.dp, Color(0xCCFA786D)))
        }

        if (isPractice && !isGameRunning && trialResults == null) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(com.example.adaptiq.R.drawable.canopy_valley),
                contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color(0x400E1E25)))
        }
        if (isGameRunning && !isGamePaused) {
            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().safeDrawingPadding()
                .padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onBack, colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0xE61A2331))) { Text("Exit", color = TextPrimary) }
                    Text("${if (isPractice) "Practice" else "Trial"} · ${timeRemainingSeconds}s",
                        Modifier.background(Color(0xE61A2331), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        color = TextPrimary, fontWeight = FontWeight.Bold)
                    Button(onClick = onPauseResume) { Text("Pause") }
                }
                Surface(shape = RoundedCornerShape(10.dp), color = Color(0xDD182330)) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        hudTick
                        Text("${renderer.metersRun.toInt()} m  ·  ${renderer.coins} coins  ·  ${renderer.score} pts",
                            style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                        val hazard = renderer.upcoming
                        val cue = if (hazard == null) statusText else {
                            val lane = when (hazard.lane) { 0 -> "Left"; 1 -> "Middle"; else -> "Right" }
                            val action = when (hazard.type) {
                                com.example.adaptiq.ui.screens.RunnerObstacleType.JUMP_HURDLE -> "Log"
                                com.example.adaptiq.ui.screens.RunnerObstacleType.SLIDE_ARCH -> "Arch"
                                com.example.adaptiq.ui.screens.RunnerObstacleType.DODGE_ROADBLOCK -> "Barrier"
                            }
                            "$lane lane · $action · ${hazard.secondsLeft}s"
                        }
                        if (hazard != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 2.dp)) {
                                for (lane in 0..2) {
                                    val fill = if (lane == hazard.lane) Color(0xFFFFBC78) else Color(0xFF465767)
                                    Box(Modifier.size(width=27.dp,height=4.dp).background(fill, RoundedCornerShape(2.dp)))
                                }
                            }
                        }
                        Text(cue, style = MaterialTheme.typography.labelMedium, color = if (hazard != null) Color(0xFFFFD29A) else AccentTeal)
                    }
                }
            }
        }
        // 4. PRACTICE LAUNCH OVERLAY
        if (isPractice && !isGameRunning && trialResults == null) {
            AdaptIQSurfaceCard(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                shape = RoundedCornerShape(18.dp),
                containerColor = SurfaceElevatedVariant,
                borderColor = AccentTeal
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Canopy Run",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Watch the lane warning. Jump logs, slide under arches, and change lanes around barriers. Swipe left or right, up to jump, or down to slide.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (practiceEnabled) AdaptIQOutlinedButton(
                            text = "Practice Run",
                            onClick = onStartPractice,
                            modifier = Modifier.weight(1f),
                            borderColor = BorderSubtle,
                            textColor = TextPrimary
                        )

                        AdaptIQPrimaryButton(
                            text = "Start",
                            onClick = onStartOfficialTrial,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 5. PAUSE OVERLAY
        if (isGamePaused) {
            AdaptIQSurfaceCard(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                shape = RoundedCornerShape(18.dp),
                containerColor = SurfaceElevatedVariant,
                borderColor = BorderSubtle
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "⏸️ 3D RUNNER PAUSED",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Active trial countdown is paused.\nTap 'Resume' to continue the run.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    AdaptIQPrimaryButton(
                        text = "Resume Gameplay",
                        onClick = onPauseResume,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 6. TRIAL COMPLETED RESULTS DIALOG
        if (trialResults != null) {
            val res = trialResults
            AdaptIQSurfaceCard(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(20.dp),
                shape = RoundedCornerShape(18.dp),
                containerColor = SurfaceElevatedVariant,
                borderColor = StatusSuccess
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Trial completed",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = StatusSuccess
                    )
                    Text(
                        text = "Status: ${res.completionStatus} • Active time: ${res.durationSeconds.toInt()}s",
                        fontWeight = FontWeight.SemiBold,
                        color = AccentTeal,
                        fontSize = 12.sp
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = BorderSubtle)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Game Score:", color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text("${res.score} pts", fontWeight = FontWeight.Bold, color = StatusSuccess)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Obstacles Avoided / Total:", color = TextSecondary)
                        Text("${res.avoidedTotal} / ${res.encountersTotal}", color = AccentTeal)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Collisions Recorded:", color = TextSecondary)
                        Text("${res.collisionsTotal}", color = if (res.collisionsTotal > 0) StatusError else StatusSuccess)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Swipe Maneuvers:", color = TextSecondary)
                        Text("${res.actionsCount}", color = TextPrimary)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Average Reaction Latency:", color = TextSecondary)
                        Text(if (res.averageLatencyMs > 0L) "${res.averageLatencyMs} ms" else "NA", color = TextPrimary)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Distance Traveled:", color = TextSecondary)
                        Text(res.extraMetricValue, color = TextPrimary)
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    AdaptIQPrimaryButton(
                        text = if (isPractice) "Return to Game Selection" else "Record Runner & Return to Selection",
                        onClick = onActivityCompleted,
                        modifier = Modifier.fillMaxWidth()
                    )

                    AdaptIQOutlinedButton(
                        text = "Start scored trial",
                        onClick = onStartOfficialTrial,
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = BorderSubtle,
                        textColor = TextPrimary
                    )
                }
            }
        }
    }
}
