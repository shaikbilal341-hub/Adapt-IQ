package com.example.adaptiq.ui.screens

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*
import kotlinx.coroutines.delay

private data class ScrollTask(
    val id: String,
    val title: String,
    val instruction: String,
    val actionLabel: String
)

@Composable
fun ScrollingActivityScreen(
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
    RepeatedResearchTask(onActivityCompleted) { trial, finish ->
        ScrollingActivityScreenTrial({ expected, detected, result, attempt, duration, detail ->
            onLogEvent(expected, detected, result, attempt, duration, "protocol_trial=$trial,$detail")
        }, finish, onBack)
    }
}

@Composable
private fun ScrollingActivityScreenTrial(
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
    val tasks = listOf(
        ScrollTask("scroll_down", "Campus feed", "Swipe up to read the next post.", "scroll_down"),
        ScrollTask("scroll_up", "Campus feed", "Swipe down to return to the first post.", "scroll_up"),
        ScrollTask("scroll_left", "Field notes", "Swipe left to see the next field note.", "scroll_left"),
        ScrollTask("scroll_right", "Field notes", "Swipe right to return to the previous note.", "scroll_right"),
        ScrollTask("double_tap", "Study group", "Double tap the latest message.", "double_tap")
    )
    var step by remember { mutableIntStateOf(0) }
    var isPractice by remember { mutableStateOf(true) }
    var attempt by remember { mutableIntStateOf(1) }
    var feedback by remember { mutableStateOf("") }
    var locked by remember { mutableStateOf(false) }
    val task = tasks.getOrNull(step)
    val vertical = key(isPractice) { rememberScrollState() }
    val horizontal = key(isPractice) { rememberScrollState() }
    var start by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isPractice, task == null) {
        if (!isPractice && task != null) {
            start = android.os.SystemClock.elapsedRealtime()
            while (true) {
                elapsed = android.os.SystemClock.elapsedRealtime() - start
                delay(250)
            }
        }
    }
    fun report(detected: String, duration: Long, details: String) {
        if (task == null || locked) return
        locked = task.actionLabel == detected
        if (!isPractice) onLogEvent(task.actionLabel, detected, if (locked) "successful" else "incorrect",
            attempt, duration, "content=v2,step=${step + 1},$details")
        feedback = if (locked && isPractice) "Gesture recognized" else if (locked) "Gesture recorded" else "Try again. ${task.instruction}"
        attempt++
    }
    LaunchedEffect(locked, isPractice) {
        if (locked) {
            delay(400)
            step++
            locked = false
            attempt = 1
            feedback = ""
        }
    }
    if (!isPractice && task == null) {
        LaunchedEffect(Unit) { onActivityCompleted() }
        return
    }

    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader(title = "Scrolling", subtitle = "Follow each instruction inside the preview.")
        PracticeHeader(isPractice, {
            isPractice = false
            step = 0
            attempt = 1
            locked = false
            feedback = ""
        })
        if (task != null) {
            Text("${task.title}  ·  ${step + 1} / ${tasks.size}", color = AccentTeal, style = MaterialTheme.typography.labelLarge)
            Text(task.instruction, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            val capture = Modifier.pointerInput(step, isPractice) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var end = down
                    var path = 0f
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val sample = event.changes.firstOrNull { it.id == down.id } ?: break
                        path += (sample.position - end.position).getDistance()
                        end = sample
                    } while (end.pressed)
                    if (!end.pressed) {
                        val delta = end.position - down.position
                        val horizontalGesture = kotlin.math.abs(delta.x) > kotlin.math.abs(delta.y)
                        val displacement = if (horizontalGesture) delta.x else delta.y
                        val duration = (end.uptimeMillis - down.uptimeMillis).coerceAtLeast(0L)
                        if (kotlin.math.abs(displacement) >= 24.dp.toPx()) {
                            val action = if (horizontalGesture) {
                                if (displacement < 0) "scroll_left" else "scroll_right"
                            } else if (displacement < 0) "scroll_down" else "scroll_up"
                            val velocity = if (duration > 0) (path * 1000 / duration).toInt().toString() else "unavailable"
                            report(action, duration, "path_px=${path.toInt()},dx_px=${delta.x.toInt()},dy_px=${delta.y.toInt()},speed_px_s=$velocity,path_dp=${path / density},dx_widths=${delta.x / size.width.coerceAtLeast(1)},dy_heights=${delta.y / size.height.coerceAtLeast(1)}")
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 260.dp, max = 340.dp).semantics { contentDescription = "Scrolling area" }.fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(SurfaceElevatedVariant)) {
                when (step) {
                    0, 1 -> Column(Modifier.fillMaxSize().then(capture).verticalScroll(vertical), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(6) { index -> FieldPost(index, Modifier.fillMaxWidth().height(180.dp)) }
                    }
                    2, 3 -> Row(Modifier.fillMaxSize().then(capture).horizontalScroll(horizontal), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(6) { index -> FieldPost(index, Modifier.width(280.dp).fillMaxHeight()) }
                    }
                    else -> Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Fieldwork group", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                        Text("Mira  ·  09:10", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                        var firstPress by remember { mutableLongStateOf(0L) }
                        Box(Modifier.background(SurfaceElevated, RoundedCornerShape(12.dp)).pointerInput(isPractice) {
                            detectTapGestures(onPress = {
                                val now = android.os.SystemClock.uptimeMillis()
                                if (now - firstPress > viewConfiguration.doubleTapTimeoutMillis) firstPress = now
                            }, onDoubleTap = {
                                report("double_tap", android.os.SystemClock.uptimeMillis() - firstPress, "message=meeting")
                            })
                        }.padding(16.dp)) { Text("Meet at the garden gate after class?", color = TextPrimary) }
                    }
                }
            }
            Text(feedback.ifEmpty { if (isPractice) "Practice preview" else "${elapsed / 1000}s elapsed" }, color = TextSecondary)
        } else {
            Text("All five actions completed.", color = AccentTeal, style = MaterialTheme.typography.titleMedium)
            Text("Choose Start recorded trial above to continue.")
        }
        AdaptIQOutlinedButton(text = "Back", onClick = onBack)
    }
}

private val fieldTitles = listOf("First light at the lake", "The ridge walk", "After the rain")
private val fieldCaptions = listOf("Lake journal", "Trail journal", "Weather journal")
private val skyColors = listOf(Color(0xFFFFD6A2), Color(0xFFC0D6FF), Color(0xFFBCE5DD))

@Composable
private fun FieldPost(index: Int, modifier: Modifier) {
    val variant = index % fieldTitles.size
    Box(modifier.clip(RoundedCornerShape(12.dp))) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            drawRect(skyColors[variant])
            val w = size.width
            val h = size.height
            drawCircle(Color(0xFFFFF4D2), h * 0.13f, Offset(w * (0.24f + variant * 0.2f), h * 0.25f))
            for (layer in 0..2) {
                val path = androidx.compose.ui.graphics.Path()
                val base = h * (0.46f + 0.14f * layer)
                path.moveTo(0f, h)
                for (part in 0..12) {
                    val wave = kotlin.math.sin((part * 0.64 + index * 0.7 + layer)).toFloat()
                    path.lineTo(w * part / 12f, base + wave * h * 0.105f)
                }
                path.lineTo(w, h)
                path.close()
                drawPath(path, when (layer) { 0 -> Color(0xFF659185); 1 -> Color(0xFF365E59); else -> Color(0xFF193D40) })
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(fieldCaptions[variant], color = Color.White, style = MaterialTheme.typography.labelSmall)
            Text(fieldTitles[variant], color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
    }
}
