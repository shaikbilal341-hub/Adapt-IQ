package com.example.adaptiq.ui.screens

import android.content.pm.ActivityInfo
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private enum class MatchPhase { INTRO, PLAY, PAUSED, RESULT }
private val symbols = listOf("Triangle", "Diamond", "Pentagon", "Hexagon", "Seven-point ring", "Octagon")
private const val MATCH_SEED = 7319

@Composable
fun PortraitMatchGame(
    durationSeconds: Int,
    difficulty: String,
    practiceEnabled: Boolean,
    onOfficialStart: () -> Unit,
    onLogEvent: (String, String, String, Int, Long, String) -> Unit,
    onActivityCompleted: () -> Unit,
    onBack: () -> Unit
) {
    val activity = LocalContext.current as? ComponentActivity
    val pairCount = when (difficulty) { "EASY" -> 3; "HARD" -> 6; else -> 4 }
    val limit = durationSeconds.coerceAtLeast(1) * 1000L
    var phase by remember { mutableStateOf(MatchPhase.INTRO) }
    var official by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var segmentStart by remember { mutableLongStateOf(0L) }
    var segmentBase by remember { mutableLongStateOf(0L) }
    var firstCard by remember { mutableIntStateOf(-1) }
    var secondCard by remember { mutableIntStateOf(-1) }
    var firstTapMs by remember { mutableLongStateOf(0L) }
    var hideAt by remember { mutableLongStateOf(0L) }
    val solved = remember { mutableStateListOf<Int>() }
    val deck = remember(round, pairCount, official) {
        val seed = MATCH_SEED + round + if (official) 0 else 1_000_000
        (0 until pairCount).flatMap { listOf(it, it) }.shuffled(Random(seed))
    }
    fun activeMs() = (segmentBase + SystemClock.elapsedRealtime() - segmentStart).coerceIn(0L, limit)
    fun pause() {
        if (phase == MatchPhase.PLAY) {
            elapsed = activeMs()
            segmentBase = elapsed
            phase = MatchPhase.PAUSED
        }
    }
    fun start(scored: Boolean) {
        if (scored) onOfficialStart()
        official = scored
        score = 0
        round = 0
        solved.clear()
        firstCard = -1
        secondCard = -1
        elapsed = 0
        segmentBase = 0
        segmentStart = SystemClock.elapsedRealtime()
        attempt++
        if (scored) onLogEvent("start", "start", "successful", attempt, 0L,
            "game_version=1,seed=$MATCH_SEED,difficulty=$difficulty,duration_s=$durationSeconds")
        phase = MatchPhase.PLAY
    }
    fun exit() {
        if (official && phase in listOf(MatchPhase.PLAY, MatchPhase.PAUSED))
            onLogEvent("complete_trial", "exit", "interrupted", attempt,
                if (phase == MatchPhase.PLAY) activeMs() else elapsed, "pairs=$score")
        onBack()
    }
    BackHandler { exit() }
    DisposableEffect(activity) {
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val listener = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) pause() }
        activity?.lifecycle?.addObserver(listener)
        onDispose {
            activity?.lifecycle?.removeObserver(listener)
            if (previous != null) activity?.requestedOrientation = previous
        }
    }
    LaunchedEffect(phase) {
        while (phase == MatchPhase.PLAY) {
            elapsed = activeMs()
            if (elapsed >= limit) {
                phase = MatchPhase.RESULT
                if (official) {
                    onLogEvent("complete_trial", "completed_trial", "successful", attempt, elapsed, "pairs=$score")
                    onActivityCompleted()
                }
            } else if (secondCard >= 0 && elapsed >= hideAt) {
                if (solved.size == deck.size) { round++; solved.clear() }
                firstCard = -1
                secondCard = -1
            }
            delay(40)
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Signal pairs", style = MaterialTheme.typography.headlineMedium)
        when (phase) {
            MatchPhase.INTRO -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(0, 1, 2, 0).forEach { index ->
                        Surface(modifier = Modifier.weight(1f).aspectRatio(1f), shape = MaterialTheme.shapes.medium,
                            color = if (index == 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                            Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                                MatchSymbol(index, if (index == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                Text("Turn over two tiles with the same symbol. Remember where each shape appears. A fresh board opens when you match every pair.")
                Text("$pairCount pairs per board  ·  $durationSeconds seconds")
                Button(modifier = Modifier.fillMaxWidth(), onClick = { start(true) }) { Text("Start") }
                if (practiceEnabled) OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { start(false) }) { Text("Practice") }
            }
            MatchPhase.PAUSED -> {
                Text("Game paused")
                Button(onClick = { segmentStart = SystemClock.elapsedRealtime(); phase = MatchPhase.PLAY }) { Text("Resume") }
            }
            MatchPhase.RESULT -> {
                Text(if (official) "Trial complete" else "Practice complete")
                Text("$score pairs matched in $durationSeconds seconds")
                Button(onClick = { if (official) onActivityCompleted() else phase = MatchPhase.INTRO }) {
                    Text(if (official) "Finish trial" else "Return to instructions")
                }
            }
            MatchPhase.PLAY -> {
                Text("${(limit - elapsed + 999) / 1000}s remaining  ·  $score pairs  ·  Board ${round + 1}")
                LinearProgressIndicator(progress = elapsed.toFloat() / limit, modifier = Modifier.fillMaxWidth())
                val columns = if (pairCount == 4) 2 else 3
                deck.indices.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { index ->
                            val open = index == firstCard || index == secondCard || index in solved
                            val shape = deck[index]
                            val label = if (open) symbols[shape] else "Hidden tile ${index + 1}"
                            FilledTonalButton(modifier = Modifier.weight(1f).height(60.dp).semantics { contentDescription = label },
                                enabled = !open && secondCard < 0, onClick = {
                                    val now = activeMs()
                                    if (now < limit && firstCard < 0) {
                                        firstCard = index
                                        firstTapMs = now
                                        if (official) onLogEvent("select_tile", "flip", "selected", attempt, -1, "round=$round,tile=$index")
                                    } else if (now < limit) {
                                        secondCard = index
                                        val match = deck[firstCard] == shape
                                        if (match) { solved.add(firstCard); solved.add(index); score++ }
                                        hideAt = now + 650
                                        if (official) onLogEvent("match_symbol", "select_tile", if (match) "matched" else "mismatch",
                                            attempt, now - firstTapMs, "round=$round,first=$firstCard,second=$index")
                                    }
                                }) {
                                if (open) MatchSymbol(shape, MaterialTheme.colorScheme.onSurface)
                                else Text("◇", style = MaterialTheme.typography.headlineSmall)
                            }
                        }
                    }
                }
                OutlinedButton(onClick = { pause() }) { Text("Pause") }
            }
        }
        TextButton(onClick = { exit() }) { Text("Exit game") }
    }
}

@Composable
private fun MatchSymbol(shape: Int, color: Color) {
    Canvas(Modifier.size(32.dp)) {
        val sides = shape + 3
        val radius = size.minDimension * .44f
        val path = Path()
        repeat(sides) { i ->
            val angle = 2 * PI * i / sides - PI / 2
            val x = center.x + radius * cos(angle).toFloat()
            val y = center.y + radius * sin(angle).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, color, style = Stroke(2.dp.toPx()))
        repeat(shape + 1) { i ->
            val angle = 2 * PI * i / (shape + 1)
            drawCircle(color, 1.4.dp.toPx(), center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * (radius * .44f))
        }
    }
}
