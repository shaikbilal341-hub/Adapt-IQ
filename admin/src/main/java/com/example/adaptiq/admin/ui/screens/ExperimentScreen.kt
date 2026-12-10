package com.example.adaptiq.admin.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.adaptiq.admin.sync.AdminApiClient
import com.google.gson.JsonObject
import kotlinx.coroutines.launch
import java.time.Instant

@Composable
fun ExperimentScreen(token: String, back: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    var capacity by remember { mutableStateOf("20") }
    var category by remember { mutableStateOf("BOTH") }
    var records by remember { mutableStateOf(emptyList<JsonObject>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val api = AdminApiClient.api
    val auth = "Bearer $token"
    fun update(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
                val response = api.listExperiments(auth)
                check(response.isSuccessful) { "Could not load experiments (HTTP ${response.code()})" }
                records = response.body().orEmpty()
                message = ""
            } catch (e: Exception) { message = e.localizedMessage.orEmpty() }
            finally { busy = false }
        }
    }
    LaunchedEffect(token) { update {} }
    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = back) { Text("Back to dashboard") }
        Text("Research experiments", style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(name, { name = it }, label = { Text("Experiment name") })
        OutlinedTextField(instructions, { instructions = it }, label = { Text("Participant instructions") })
        OutlinedTextField(capacity, { capacity = it }, label = { Text("Participant limit") })
        Row { listOf("BOTH", "ADULT", "CHILD").forEach {
            TextButton(onClick = { category = it }, enabled = category != it) { Text(it) }
        } }
        Text("Preset: typing, gestures and scrolling in order. One 60-second trial each, with practice. Enrollment opens today for seven days.")
        Button(enabled = !busy && name.isNotBlank() && (capacity.toIntOrNull() ?: 0) > 0, onClick = {
            update {
                val start = Instant.now()
                val end = start.plusSeconds(7 * 86400L).toString()
                val activities = listOf("typing", "gestures", "scrolling").map {
                    mapOf("activity" to it, "durationSeconds" to 60, "trials" to 1)
                }
                val result = api.createExperiment(auth, mapOf("name" to name.trim(), "description" to "",
                    "instructions" to instructions, "category" to category, "capacity" to capacity.toInt(),
                    "startsAt" to start.toString(), "endsAt" to end, "deadline" to end,
                    "randomized" to false, "practice" to true, "activities" to activities))
                check(result.isSuccessful) { "Could not create draft (HTTP ${result.code()})" }
                name = ""
            }
        }) { Text("Create draft") }
        if (message.isNotBlank()) Text(message)
        records.forEach { item ->
            val status = item["status"].asString
            Text(item["name"].asString + " · " + status)
            Text("Join code: " + item["joinCode"].asString)
            val actions = when (status) {
                "Draft" -> listOf("Active", "Archived")
                "Active" -> listOf("Paused", "Closed")
                "Paused" -> listOf("Active", "Closed")
                "Closed" -> listOf("Archived")
                else -> emptyList()
            }
            actions.forEach { next ->
                TextButton(enabled = !busy, onClick = { update {
                    val result = api.changeExperimentStatus(auth, item["id"].asString, mapOf("status" to next))
                    check(result.isSuccessful) { "Status update failed (HTTP ${result.code()})" }
                } }) { Text("Set " + next) }
            }
        }
    }
}
