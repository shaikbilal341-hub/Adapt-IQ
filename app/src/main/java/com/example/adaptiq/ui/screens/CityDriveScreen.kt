package com.example.adaptiq.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*

@Composable
internal fun LandscapeDrivingGameView(
    durationSeconds: Int, practiceEnabled: Boolean, difficulty: String, trialAttemptId: Int,
    isPractice: Boolean, isGameRunning: Boolean, isGamePaused: Boolean, timeRemainingSeconds: Int,
    trialResults: GamingTrialResults?, onStartPractice: () -> Unit, onStartOfficialTrial: () -> Unit,
    onPauseResume: () -> Unit,
    onLogEvent: (String,String,String,Int,Long,String) -> Unit,
    onTrialFinished: (GamingTrialResults) -> Unit, onActivityCompleted: () -> Unit, onBack: () -> Unit
) {
    val activity = LocalContext.current as? Activity
    DisposableEffect(activity) {
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { if (previous != null) activity.requestedOrientation = previous }
    }
    BackHandler(onBack = onBack)
    val logger by rememberUpdatedState(onLogEvent)
    val game = remember(trialAttemptId, difficulty, isPractice) {
        CityDriveModel(difficulty) { expected, detected, result, duration, detail ->
            if (!isPractice) logger(expected,detected,result,trialAttemptId,duration,detail)
        }
    }
    val frame = remember(game) { mutableIntStateOf(0) }
    val hud = remember(game) { mutableIntStateOf(0) }
    val live = isGameRunning && !isGamePaused
    LaunchedEffect(game,live) {
        if (!live) { game.releaseControls(); return@LaunchedEffect }
        var previous = withFrameNanos { it }
        var lastHud = previous
        while (true) {
            withFrameNanos { now ->
                game.advance((now-previous)/1e9)
                previous = now
                frame.intValue++
                if (now-lastHud >= 90_000_000L) { hud.intValue++; lastHud = now }
            }
        }
    }
    LaunchedEffect(game,isGameRunning,timeRemainingSeconds) {
        if (!isGameRunning && timeRemainingSeconds == 0 && trialResults == null) {
            game.releaseControls()
            onTrialFinished(GamingTrialResults("Dusk Highway",durationSeconds.toFloat(),game.score,
                game.avoided+game.collisions, game.avoided, game.collisions,game.inputs,game.averageReaction,
                "Distance traveled","${game.distance.toInt()} m","COMPLETED",
                "stops=${game.goodStops},missed_stops=${game.missedStops}"))
        }
    }
    val scratchPath = remember { Path() }
    Box(Modifier.fillMaxSize().background(BackgroundDark)) {
        Canvas(Modifier.fillMaxSize().graphicsLayer()) { cityBackdrop() }
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "City driving course" }) {
            frame.intValue
            cityRoad(game,scratchPath)
        }
        if (isGameRunning && !isGamePaused) {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal=12.dp,vertical=4.dp)) {
                val compact = maxWidth < 560.dp || maxHeight < 300.dp
                DriveHud(game,hud,timeRemainingSeconds,compact,onBack,onPauseResume)
                val wheelSize = minOf(if (compact) 91.dp else 120.dp, maxWidth * .26f, maxHeight * .48f)
                Canvas(Modifier.align(Alignment.BottomStart).width(wheelSize * 1.47f).height(wheelSize)
                    .semantics { contentDescription = "Steering wheel" }
                    .pointerInput(game) {
                        // Only the thumb that starts on this pad controls steering. The second thumb can brake.
                        val travel = if (compact) 52.dp.toPx() else 66.dp.toPx()
                        try {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()
                                game.beginSteering()
                                var last = down.position
                                var pathPx = 0f
                                var touchMs = down.uptimeMillis
                                do {
                                    val touch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                    pathPx += (touch.position - last).getDistance()
                                    last = touch.position
                                    touchMs = touch.uptimeMillis
                                    game.steer((touch.position.x - down.position.x) / travel)
                                    touch.consume()
                                } while (touch.pressed)
                                game.endSteering(",path_dp=${pathPx/density},dx_dp=${(last.x-down.position.x)/density}" +
                                    ",dy_dp=${(last.y-down.position.y)/density}", touchMs - down.uptimeMillis)
                            }
                        } finally { game.endSteering() }
                    }) {
                    frame.intValue
                    val radius = size.height * .39f
                    val padColor = if (game.wheelHeld) Color(0xED21384A) else Color(0xD6192433)
                    drawRoundRect(padColor, cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()))
                    for (side in -1..1 step 2) {
                        val tip = Offset(center.x+side*(radius+14.dp.toPx()),center.y)
                        val arm = 5.dp.toPx()
                        drawLine(AccentTeal, tip, tip + Offset(-side*arm,-arm),2.dp.toPx(),StrokeCap.Round)
                        drawLine(AccentTeal, tip, tip + Offset(-side*arm,arm),2.dp.toPx(),StrokeCap.Round)
                    }
                    drawCircle(Color(0xFF101823),radius*1.12f)
                    rotate(game.wheel*106f) {
                        drawCircle(Color(0xFFA5B3C5),radius,style=Stroke(radius*.15f))
                        for (degrees in listOf(0f,115f,245f)) rotate(degrees) {
                            drawLine(Color(0xFF8192A6),center,Offset(center.x,center.y+radius*.92f),radius*.12f,StrokeCap.Round)
                        }
                        drawCircle(Color(0xFF33465C),radius*.34f)
                        drawLine(AccentTeal,Offset(center.x,center.y-radius*1.05f),Offset(center.x,center.y-radius*.79f),radius*.13f)
                    }
                }
                DrivePedals(game,compact,Modifier.align(Alignment.BottomEnd))

            }
        } else {
            Box(Modifier.fillMaxSize().background(Color(0x660E1420)))
            Column(Modifier.align(Alignment.Center).safeDrawingPadding().widthIn(max=470.dp)
                .fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp)) {
                AdaptIQSurfaceCard(contentPadding=PaddingValues(16.dp)) {
                    Text(when { isGamePaused -> "Drive paused"; trialResults != null -> "Drive complete"; else -> "Dusk Highway" },
                        style=MaterialTheme.typography.headlineSmall,color=TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(when {
                        isGamePaused -> "Your trial timer is paused."
                        trialResults != null -> "${game.distance.toInt()} m  ·  ${game.avoided} clean passes  ·  ${game.goodStops} signal stops"
                        else -> "Drag your left thumb across the wheel to place the car. A short drag makes a small correction. Lift to hold your line. Slide your right thumb from Gas to Brake at red lights."
                    },color=TextSecondary, style=MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        AdaptIQPrimaryButton(when { isGamePaused -> "Resume"; trialResults != null && !isPractice -> "Finish"; else -> "Start" },
                            when { isGamePaused -> onPauseResume; trialResults != null && !isPractice -> onActivityCompleted; else -> onStartOfficialTrial })
                        if (practiceEnabled && isPractice && !isGamePaused && trialResults == null)
                            AdaptIQOutlinedButton("Practice",onStartPractice)
                        AdaptIQOutlinedButton("Exit",onBack)
                    }
                }
            }
        }
    }
}

@Composable
private fun DrivePedals(game: CityDriveModel, compact: Boolean, modifier: Modifier) {
    val width = if (compact) 62.dp else 76.dp
    val brakeHeight = 68.dp
    val gasHeight = if (compact) 79.dp else 96.dp
    val gap = 8.dp
    var gasHeld by remember(game) { mutableStateOf(false) }
    var brakeHeld by remember(game) { mutableStateOf(false) }
    Row(modifier.pointerInput(game,width,gasHeight) {
        val pedalWidth = width.toPx()
        val gasLeft = pedalWidth + gap.toPx()
        val brakeTop = (gasHeight-brakeHeight).toPx()
        fun change(brake: Boolean, gas: Boolean) {
            if (brakeHeld != brake) { brakeHeld = brake; game.pedal(true,brake) }
            if (gasHeld != gas) { gasHeld = gas; game.pedal(false,gas) }
        }
        fun isBrake(p: Offset) = p.x in 0f..pedalWidth && p.y in brakeTop..size.height.toFloat()
        fun isGas(p: Offset) = p.x in gasLeft..size.width.toFloat() && p.y in 0f..size.height.toFloat()
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                change(isBrake(down.position),isGas(down.position))
                down.consume()
                do {
                    val touches = awaitPointerEvent().changes
                    change(touches.any { it.pressed && isBrake(it.position) },
                        touches.any { it.pressed && isGas(it.position) })
                    touches.forEach { it.consume() }
                } while (touches.any { it.pressed })
            }
        } finally { change(false,false) }
    }, horizontalArrangement=Arrangement.spacedBy(gap), verticalAlignment=Alignment.Bottom) {
        PedalFace("Brake",brakeHeld,Color(0xFFFFA894),Modifier.width(width).height(brakeHeight))
        PedalFace("Gas",gasHeld,Color(0xFFA4E7BC),Modifier.width(width).height(gasHeight))
    }
}

@Composable
private fun PedalFace(label: String, pressed: Boolean, accent: Color, modifier: Modifier) {
    val ink = if (pressed) TextDark else accent
    Column(modifier.background(if(pressed) accent else Color(0xED202E3C),RoundedCornerShape(14.dp))
        .border(2.dp,accent,RoundedCornerShape(14.dp)).semantics { contentDescription = label },
        verticalArrangement=Arrangement.Center, horizontalAlignment=Alignment.CenterHorizontally) {
        Canvas(Modifier.width(26.dp).height(14.dp)) {
            for (i in 1..3) {
                val y = size.height*i/4f
                drawLine(ink.copy(alpha=.72f), Offset(0f,y),Offset(size.width,y),1.6.dp.toPx(),StrokeCap.Round)
            }
        }
        Text(label,color=ink,fontWeight=FontWeight.Bold)
    }
}

@Composable
private fun DriveHud(game: CityDriveModel, tick: IntState, remaining: Int, compact: Boolean,
                     onBack: () -> Unit, onPause: () -> Unit) {
    tick.intValue
    val gap = game.signalGap.toInt().coerceAtLeast(0)
    val signal = when {
        game.cleared -> if(game.signalGap >= 0f) "Green · go" else game.feedback
        gap <= 12 && game.speed < 1f -> "Hold brake at the line"
        game.shouldBrake -> "Brake now · ${gap} m"
        game.signalWarned -> "Red light · ${gap} m"
        game.nearestTrafficGap < 30f -> "Traffic in your lane · ${game.nearestTrafficGap.toInt()} m"
        else -> game.feedback.ifEmpty { "Follow the road" }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
        Button(onClick=onBack) { Text("Exit") }
        Column(Modifier.weight(1f).padding(horizontal=6.dp).background(Color(0xE51A2331),RoundedCornerShape(12.dp))
            .padding(horizontal=10.dp,vertical=4.dp)) {
            Text("${game.speed.toInt()} km/h    ${remaining}s" + if(compact) "" else "    ${game.distance.toInt()} m   ·   ${game.score} pts",
                color=TextPrimary,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.labelLarge)
            Canvas(Modifier.fillMaxWidth().height(5.dp)) {
                val gapWidth = size.width / 3f
                for (i in 0..2) {
                    val left = gapWidth*i
                    drawLine(Color(0xFF506073),Offset(left+2f,center.y),Offset(left+gapWidth-2f,center.y),2f)
                }
                val marker = ((game.laneX+1.5f)/3f)*size.width
                drawCircle(AccentTeal, 2.3.dp.toPx(), Offset(marker,center.y))
            }
            Text(signal.ifEmpty { "Follow the road" },color=if(game.signalWarned) StatusWarning else StatusSuccess,
                style=MaterialTheme.typography.labelMedium)
        }
        Button(onClick=onPause) { Text("Pause") }
    }
}
