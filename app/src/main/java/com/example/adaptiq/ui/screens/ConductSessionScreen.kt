package com.example.adaptiq.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.adaptiq.data.ActivityStatus
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.theme.*

data class ActivityItem(val key: String, val title: String, val status: ActivityStatus, val available: Boolean = true)

val activityGuide = mapOf(
    "early_bubbles_v1" to "Point to the bubble and say “pop”. Let the child touch it.",
    "early_roll_v1" to "Trace a slide in the air. Let the child slide one finger across the ball toward the hoop.",
    "early_shapes_v1" to "Point to the top shape. Ask the child to touch the same shape below.",
    "holding_phone" to "Hold the phone in your usual grip and keep it still.",
    "tap_precision" to "Tap the center of each circle as it appears.",
    "reaction_time" to "Wait for the signal, then tap as quickly as you can.",
    "typing" to "Copy the sentence on screen using your usual keyboard.",
    "gestures" to "Follow the prompts for swipes and taps.",
    "scrolling" to "Scroll through the feed in the direction shown.",
    "drag_drop" to "Drag the tile into the destination box, then release.",
    "target_tracking" to "Follow the moving dot with one finger, then lift.",
    "slider_control" to "Move the slider to the displayed value and release.",
    "visual_search" to "Find the requested symbol among the other symbols.",
    "navigation" to "Use the menu to reach the requested screen.",
    "multi_touch" to "Use two fingers to pinch or spread as shown.",
    "mixed_interaction" to "Follow the sequence of different touch actions.",
    "portrait_match" to "Turn over pairs of tiles and match their symbols.",
    "portrait_runner" to "Swipe to change lanes and avoid obstacles.",
    "landscape_driving" to "Turn the phone sideways and steer through traffic."
)

@Composable
fun ConductSessionScreen(
    activities: List<ActivityItem>, instructions: String, onSelectActivity: (String) -> Unit,
    onViewCompletion: () -> Unit, onOptions: () -> Unit
) {
    val games = setOf("portrait_match", "portrait_runner", "landscape_driving")
    var filter by rememberSaveable { mutableStateOf("All") }
    val finished = activities.count { it.status == ActivityStatus.COMPLETED }
    val skipped = activities.count { it.status == ActivityStatus.SKIPPED }
    AdaptIQScreenContainer(scrollable = true) {
        AdaptIQSectionHeader("Your activities", instructions)
        AdaptIQSurfaceCard(contentPadding = PaddingValues(14.dp)) {
            Text("$finished of ${activities.size} done" + if (skipped > 0) " · $skipped skipped" else "", color = TextPrimary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            AdaptIQProgressIndicator(if (activities.isEmpty()) 0f else (finished + skipped).toFloat() / activities.size)
        }
        if (activities.isNotEmpty() && finished + skipped == activities.size)
            AdaptIQPrimaryButton("View session summary", onViewCompletion, Modifier.fillMaxWidth())
        if (activities.any { it.key in games } && activities.any { it.key !in games }) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Tasks", "Games").forEach { label ->
                    FilterChip(selected = filter == label, onClick = { filter = label }, label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AccentTeal, selectedLabelColor = TextDark))
                }
            }
        }
        activities.filter { filter == "All" || (it.key in games) == (filter == "Games") }.forEach { item ->
            val done = item.status == ActivityStatus.COMPLETED
            AdaptIQSurfaceCard(onClick = if (item.available && !done) { { onSelectActivity(item.key) } } else null,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ActivityMark(done, item.key in games)
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = TextPrimary, style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(3.dp))
                        Text(when {
                            item.status == ActivityStatus.SKIPPED -> "Skipped"
                            done -> "✓ Done"
                            !item.available -> "Available after the previous activity"
                            item.status == ActivityStatus.IN_PROGRESS -> "Resume activity  ›"
                            else -> "Open activity  ›"
                        }, color = when { done -> StatusSuccess; item.available -> AccentTeal; else -> TextSecondary },
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        AdaptIQOutlinedButton("Session options", onOptions, Modifier.fillMaxWidth())
    }
}

@Composable
private fun ActivityMark(done: Boolean, game: Boolean) {
    val ink = when { done -> StatusSuccess; game -> AccentBlue; else -> AccentTeal }
    Canvas(Modifier.size(40.dp).background(ink.copy(alpha = 0.12f), RoundedCornerShape(12.dp)).padding(9.dp)) {
        val u = size.minDimension
        val line = u * 0.09f
        when {
            done -> {
                val corner = Offset(u * 0.40f, u * 0.72f)
                drawLine(ink, Offset(u * 0.12f, u * 0.48f), corner, line, StrokeCap.Round)
                drawLine(ink, corner, Offset(u * 0.88f, u * 0.22f), line, StrokeCap.Round)
            }
            game -> {
                for (x in 0..1) for (y in 0..1) {
                    drawRect(ink, Offset(u * (0.08f + x * 0.50f), u * (0.08f + y * 0.50f)),
                        Size(u * 0.34f, u * 0.34f))
                }
            }
            else -> {
                drawCircle(ink, u * 0.40f, style = Stroke(line))
                drawCircle(ink, u * 0.13f)
            }
        }
    }
}
