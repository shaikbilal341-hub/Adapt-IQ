package com.example.adaptiq.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*

private val playField = Color(0xFF17283E)
private val mint = Color(0xFF8BE6C4)
private val apricot = Color(0xFFFFC188)

@Composable
internal fun EarlyPlayScreen(
    activity: String, onEvent: (String, String, String, Int, Long, String) -> Unit,
    onFinish: () -> Unit, onSkip: () -> Unit, onBack: () -> Unit
) {
    val protocol = LocalResearchProtocol.current
    val trials = requireNotNull(protocol.trials)
    var round by remember { mutableIntStateOf(1) }
    var attempt by remember { mutableIntStateOf(0) }
    var started by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var onset by remember { mutableLongStateOf(0L) }
    var confirmSkip by remember { mutableStateOf(false) }
    var retry by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        protocol.onOfficialStart()
        onset = SystemClock.elapsedRealtime()
        started = true
    }
    val displayed = round
    fun record(action: String, correct: Boolean, detail: String) {
        if (!started || done || confirmSkip || displayed != round) return
        attempt++
        onEvent(activity, action, if (correct) "successful" else "incorrect", attempt,
            SystemClock.elapsedRealtime() - onset, "round=$round,$detail")
        retry = !correct
        if (!correct) return
        if (round == trials) {
            done = true
            onFinish()
        } else {
            round++
            protocol.onTrialChanged(round)
            onset = SystemClock.elapsedRealtime()
        }
    }

    AdaptIQScreenContainer(scrollable = true) {
        val prompt = when (activity) {
            "early_bubbles_v1" -> "Pop the bubble"
            "early_roll_v1" -> "Roll the ball to the hoop"
            else -> "Find the same shape"
        }
        AdaptIQSectionHeader(prompt, "Turn $round of $trials")
        key(round) {
            when (activity) {
                "early_bubbles_v1" -> BubbleBoard(round, ::record)
                "early_roll_v1" -> RollBoard(::record)
                else -> ShapeBoard(round, ::record)
            }
        }
        if (retry) Text("Try again when ready.", color = TextSecondary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onBack) { Text("Back") }
            TextButton(onClick = { confirmSkip = true }, enabled = started && !done) { Text("Grown-up: skip") }
        }
    }
    if (confirmSkip) AlertDialog(onDismissRequest = { confirmSkip = false },
        title = { Text("Skip this activity?") },
        text = { Text("Any touches already recorded are kept. The activity will be marked skipped.") },
        confirmButton = { TextButton(onClick = {
            if (!done) { done = true; onSkip() }
        }) { Text("Skip activity") } },
        dismissButton = { TextButton(onClick = { confirmSkip = false }) { Text("Keep playing") } })
}

private typealias PlayResponse = (String, Boolean, String) -> Unit

@Composable
private fun Modifier.playTap(label: String, respond: (String) -> Unit): Modifier {
    val latest by rememberUpdatedState(respond)
    return semantics {
        contentDescription = label
        onClick { latest("input=accessibility"); true }
    }.pointerInput(Unit) {
        detectTapGestures { p ->
            latest("input=touch,x_norm=${p.x/size.width},y_norm=${p.y/size.height}")
        }
    }
}

@Composable
private fun BubbleBoard(round: Int, respond: PlayResponse) {
    val positions = listOf(Alignment.Center, Alignment.TopStart, Alignment.BottomEnd)
    BoxWithConstraints(Modifier.fillMaxWidth().height(248.dp).clip(RoundedCornerShape(24.dp)).background(playField)
        .pointerInput(round) { detectTapGestures { p ->
            respond("miss", false, "input=touch,board_x_norm=${p.x/size.width},board_y_norm=${p.y/size.height}")
        } }.padding(16.dp)) {
        val diameter = minOf(maxWidth, maxHeight, 110.dp)
        Canvas(Modifier.align(positions[(round-1) % positions.size]).size(diameter)
            .playTap("Bubble") { detail -> respond("tap_bubble", true, detail) }) {
            val r = size.minDimension * .47f
            drawCircle(Brush.radialGradient(listOf(Color(0xFFB4F5E1), Color(0xFF46BAAF)), center, r), r)
            drawCircle(mint, r, style = Stroke(2.dp.toPx()))
            drawCircle(Color.White.copy(alpha = .75f), r * .12f, center + Offset(-r*.4f, -r*.42f))
        }
    }
}

@Composable
private fun RollBoard(respond: PlayResponse) {
    var travel by remember { mutableFloatStateOf(0f) }
    val latest by rememberUpdatedState(respond)
    Canvas(Modifier.fillMaxWidth().height(206.dp).clip(RoundedCornerShape(24.dp))
        .background(playField).semantics { contentDescription = "Ball and hoop"
            onClick("Roll ball") { latest("roll_ball", true, "input=accessibility"); true }
        }.pointerInput(Unit) {
            val radius = minOf(39.dp.toPx(), size.width * .14f)
            val span = size.width - 2 * (radius + 12.dp.toPx())
            if (span <= 0f) return@pointerInput
            var pathPx = 0f
            detectHorizontalDragGestures(onDragStart = { travel = 0f; pathPx = 0f },
                onDragCancel = { travel = 0f }, onDragEnd = {
                    val hit = travel >= .74f
                    latest(if (hit) "roll_ball" else "short_slide", hit,
                        "input=touch,progress=$travel,path_dp=${pathPx/density}")
                    travel = 0f
                }) { change, dx ->
                    change.consume()
                    pathPx += kotlin.math.abs(dx)
                    travel = (travel + dx/span).coerceIn(0f, 1f)
                }
        }) {
        val r = minOf(39.dp.toPx(), size.width * .14f)
        val left = r + 12.dp.toPx()
        val right = size.width - left
        val y = center.y
        drawLine(Color(0xFF405B71), Offset(left, y), Offset(right, y), 10.dp.toPx(), StrokeCap.Round)
        val mid = center.x
        drawLine(mint, Offset(mid-8.dp.toPx(), y-8.dp.toPx()), Offset(mid, y), 3.dp.toPx(), StrokeCap.Round)
        drawLine(mint, Offset(mid, y), Offset(mid-8.dp.toPx(), y+8.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
        drawCircle(mint, r + 3.dp.toPx(), Offset(right,y), style = Stroke(4.dp.toPx()))
        val ball = Offset(left + travel * (right-left), y)
        drawCircle(apricot, r, ball)
        drawCircle(Color.White.copy(alpha=.72f), r*.15f, ball+Offset(-r*.33f,-r*.36f))
    }
}

@Composable
private fun ShapeBoard(round: Int, respond: PlayResponse) {
    val circleTarget = round % 2 == 1
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(playField).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PlayShape(circleTarget, Modifier.size(76.dp).semantics {
            contentDescription = if (circleTarget) "Match this circle" else "Match this triangle"
        })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (circle in listOf(true,false)) {
                val name = if (circle) "Circle" else "Triangle"
                Box(Modifier.weight(1f).height(96.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF284057))
                    .playTap(name) { detail -> respond("select_shape", circle == circleTarget, "choice=$name,$detail") },
                    contentAlignment = Alignment.Center) {
                    PlayShape(circle, Modifier.size(62.dp))
                }
            }
        }
    }
}

@Composable
private fun PlayShape(circle: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val r = size.minDimension*.42f
        if (circle) drawCircle(mint,r)
        else drawPath(Path().apply {
            moveTo(center.x,center.y-r); lineTo(center.x+r,center.y+r); lineTo(center.x-r,center.y+r); close()
        }, mint)
    }
}
