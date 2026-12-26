package com.example.adaptiq.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*

@Composable
fun TypingActivityScreen(
    testId: String,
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
        TypingActivityScreenTrial(testId, { expected, detected, result, attempt, duration, detail ->
            onLogEvent(expected, detected, result, attempt, duration, "protocol_trial=$trial,$detail")
        }, finish, onBack)
    }
}

@Composable
private fun TypingActivityScreenTrial(
    testId: String,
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
    val sentence = "Technology is changing the way we interact with the world."
    var input by remember { mutableStateOf("") }
    var isPractice by remember { mutableStateOf(true) }
    var complete by remember { mutableStateOf(false) }
    var removed by remember { mutableIntStateOf(0) }
    var inserted by remember { mutableIntStateOf(0) }
    var incorrect by remember { mutableIntStateOf(0) }
    var start by remember { mutableLongStateOf(0L) }
    var last by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val wpm = if (elapsed > 0) (input.length * 12_000L / elapsed).toInt() else 0
    val accuracy = if (inserted == 0) 100 else 100 * (inserted - incorrect) / inserted

    LaunchedEffect(isPractice) {
        if (!isPractice) {
            focus.requestFocus()
            keyboard?.show()
            start = android.os.SystemClock.elapsedRealtime()
            last = start
            onLogEvent("typing_started", "typing_started", "successful", 1, 0L, "target_length=${sentence.length}")
        }
    }
    LaunchedEffect(start, complete) {
        if (start > 0 && !complete) {
            while (true) {
                elapsed = android.os.SystemClock.elapsedRealtime() - start
                kotlinx.coroutines.delay(250)
            }
        }
    }

    if (!isPractice && complete) {
        LaunchedEffect(Unit) { onActivityCompleted() }
        return
    }

    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader(title = "Typing", subtitle = "Copy the sentence, including its capital letter and full stop.")
        PracticeHeader(isPractice, {
            input = ""
            removed = 0
            inserted = 0
            incorrect = 0
            elapsed = 0
            complete = false
            isPractice = false
        })
        val prefix = sentence.commonPrefixWith(input).length
        AdaptIQSurfaceCard(containerColor = SurfaceElevatedVariant) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Sentence to copy", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = AccentTeal))
                    append(sentence.take(prefix))
                    pop()
                    append(sentence.drop(prefix))
                }, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            }
        }
        OutlinedTextField(
            value = input,
            onValueChange = { next ->
                if (!complete && next != input) {
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (start == 0L) start = now
                    val (common, added, deleted, errors) = measureTypingEdit(input, next, sentence)
                    removed += deleted
                    inserted += added
                    incorrect += errors
                    if (!isPractice) {
                        val action = when {
                            deleted > 0 && added > 0 -> "replace"
                            deleted > 0 -> "delete"
                            else -> "insert"
                        }
                        onLogEvent("text_edit", action, if (errors > 0) "incorrect" else "successful", 1,
                            (now - last).coerceAtLeast(0), "position=$common,inserted=$added,removed=$deleted")
                    }
                    last = now
                    input = next
                    if (next == sentence) {
                        complete = true
                        elapsed = now - start
                        keyboard?.hide()
                        if (!isPractice) {
                            val finalWpm = if (elapsed > 0) sentence.length * 12_000L / elapsed else 0L
                            val finalAccuracy = if (inserted > 0) 100 * (inserted - incorrect) / inserted else 100
                            onLogEvent("typing_completed", "typing_completed", "successful", 1, elapsed,
                                "wpm=$finalWpm,accuracy_pct=$finalAccuracy,removed_chars=$removed,inserted_chars=$inserted")
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            label = { Text("Your response") },
            supportingText = { Text(if (prefix < input.length) "Check character ${prefix + 1}." else "$prefix of ${sentence.length} characters matched") },
            isError = prefix < input.length, readOnly = complete,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, autoCorrectEnabled = false, imeAction = ImeAction.Done),
            minLines = 2, maxLines = 4
        )
        AdaptIQProgressIndicator(progress = prefix.toFloat() / sentence.length)
        Text("${elapsed / 1000}s elapsed  ·  $removed corrections", color = TextSecondary)
        if (complete) {
            Text("$wpm words/min  ·  $accuracy% insertion accuracy", color = AccentTeal, style = MaterialTheme.typography.titleMedium)
            Text("Choose Start recorded trial above to continue.")
        }
        AdaptIQOutlinedButton(text = "Back", onClick = onBack)
    }
}
