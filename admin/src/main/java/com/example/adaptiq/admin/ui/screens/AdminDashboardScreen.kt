package com.example.adaptiq.admin.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.adaptiq.admin.sync.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun displayTime(iso: String): String = runCatching {
    DateTimeFormatter.ofPattern("dd MMM, HH:mm").withZone(ZoneId.systemDefault()).format(Instant.parse(iso))
}.getOrDefault(iso)

@Composable
fun AdminDashboardScreen(token: String, onExperiments: () -> Unit, onNavigateParticipants: () -> Unit,
    onNavigateSessions: () -> Unit, onNavigateExport: () -> Unit, onLogout: () -> Unit) {
    var refresh by remember { mutableIntStateOf(0) }
    var report by remember { mutableStateOf<Dashboard?>(null) }
    var problem by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(refresh, token) {
        loading = true
        problem = ""
        try {
            val response = AdminApiClient.api.dashboard("Bearer $token")
            response.ensureSuccess()
            report = requireNotNull(response.body())
        } catch (e: Exception) { problem = e.localizedMessage.orEmpty() }
        finally { loading = false }
    }
    ConsolePage("Research overview") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { refresh++ }, enabled = !loading) { Text("Refresh") }
            TextButton(onClick = onLogout) { Text("Sign out") }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error)
        Button(onClick = onExperiments, modifier = Modifier.fillMaxWidth()) { Text("Manage experiments") }
        ConsolePanel("Research records") {
            OutlinedButton(onClick = onNavigateParticipants, modifier = Modifier.fillMaxWidth()) { Text("Participants") }
            OutlinedButton(onClick = onNavigateSessions, modifier = Modifier.fillMaxWidth()) { Text("Recording sessions") }
            OutlinedButton(onClick = onNavigateExport, modifier = Modifier.fillMaxWidth()) { Text("Preview and export datasets") }
        }
        report?.let { d ->
            Text("Server snapshot · ${displayTime(d.checkedAt)}", style = MaterialTheme.typography.labelLarge)
            ConsolePanel("Collection totals") {
                Text("${d.samples} sensor samples", style = MaterialTheme.typography.headlineSmall)
                Text("${d.events} interaction events · ${d.participants} participants")
                Text("${d.completed} of ${d.sessions} sessions complete · ${d.sessions - d.completed} incomplete")
                if (d.sessions > 0) LinearProgressIndicator(progress = { d.completed.toFloat()/d.sessions }, modifier = Modifier.fillMaxWidth())
                Text("Pending uploads on offline phones are unknown.", style = MaterialTheme.typography.bodySmall)
            }
            DistributionPanel("Experiment status", d.experiments)
            DistributionPanel("Participant categories", d.categories)
            DistributionPanel("Daily sessions · UTC", d.daily)
            DistributionPanel("Sessions by device", d.devices)
            DistributionPanel("Samples by activity", d.activities)
            DistributionPanel("Completed activities", d.activityCompletions.orEmpty())
            DistributionPanel("Daily upload batches · UTC", d.uploadTrend.orEmpty())
            ConsolePanel("Data quality") {
                Text("${d.incompleteMetadata} sessions with missing participant, age, or sensor metadata.")
                d.quality?.let { q ->
                    Text("${d.samples} samples received · about ${q.expected} expected at 10 Hz across observed recording intervals")
                    Text("${q.gaps} gaps longer than 250 ms · ${q.repeated} repeated elapsed times")
                    Text("${q.invalid} invalid timestamps · ${q.missing} samples with unavailable readings")
                }
            }
            ConsolePanel("Latest uploads") {
                if (d.uploads.isEmpty()) Text("No uploads received.")
                d.uploads.forEach { Text("${displayTime(it.receivedAt)} · batch ${it.batchIndex}\n${it.sessionId}") }
            }
            ConsolePanel("Recent participants") {
                if (d.recent.isEmpty()) Text("No sessions recorded.")
                d.recent.forEach { Text("${it.testId}\n${displayTime(it.startTime)} · ${it.status}") }
            }
        }
    }
}

@Composable
private fun DistributionPanel(title: String, values: List<Distribution>) {
    ConsolePanel(title) {
        if (values.isEmpty()) Text("No observations.")
        val max = values.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
        values.forEach {
            Text("${it.label} · ${it.count}", style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(progress = { it.count.toFloat()/max }, modifier = Modifier.fillMaxWidth())
        }
    }
}
