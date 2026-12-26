package com.example.adaptiq.admin.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.adaptiq.admin.sync.AdminApiClient
import com.google.gson.JsonObject
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.temporal.ChronoUnit

private val activityIds = listOf("typing","scrolling","gestures","portrait_runner","landscape_driving","portrait_match",
    "reaction_time","multi_touch","target_tracking","slider_control","holding_phone","navigation","tap_precision",
    "visual_search","drag_drop","mixed_interaction")

private data class ActivityDraft(val id: String, val seconds: String = "60", val trials: String = "1", val difficulty: String = "STANDARD")
private fun JsonObject.steps() = getAsJsonArray("activities")?.map { element -> element.asJsonObject.let {
    ActivityDraft(it.string("activity"),it.string("durationSeconds"),it.string("trials"),it.string("difficulty").ifBlank { "STANDARD" })
} }.orEmpty()

@Composable
fun ExperimentScreen(token: String, back: () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<JsonObject?>(null) }
    var records by remember { mutableStateOf(emptyList<JsonObject>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val api = AdminApiClient.api
    val auth = "Bearer $token"
    fun update(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try {
                action()
                val response = api.listExperiments(auth)
                response.ensureSuccess()
                records = response.body().orEmpty()
            } catch (e: Exception) { message = e.localizedMessage.orEmpty() }
            finally { busy = false }
        }
    }
    LaunchedEffect(token) { update {} }
    if (editing) {
        val close = { editing = false; message = "" }
        androidx.activity.compose.BackHandler(onBack = close)
        ProtocolEditor(selected, busy, message, close) { body ->
            update {
                val record = selected
                if (record == null) api.createExperiment(auth,body).ensureSuccess()
                else api.editExperiment(auth,record.string("id"),body).ensureSuccess()
                editing = false
            }
        }
        return
    }
    ConsolePage("Experiments", back) {
        Button(enabled = !busy, onClick = { selected = null; message = ""; editing = true }, modifier = Modifier.fillMaxWidth()) { Text("New experiment") }
        OutlinedButton(enabled = !busy, onClick = { update {} }) { Text("Refresh") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
        if (!busy && records.isEmpty() && message.isEmpty()) Text("Create a draft to configure the first experiment.")
        records.forEach { item -> key(item.string("id")) {
            val id = item.string("id")
            val status = item.string("status")
            var expanded by remember { mutableStateOf(false) }
            var participant by remember { mutableStateOf("") }
            ConsolePanel(item.string("name")) {
                Text("$status · version ${item.string("version")} · ${item.getAsJsonObject("_count")?.string("assignments") ?: "0"} / ${item.string("capacity")} seats")
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide details" else "View protocol and actions") }
                if (expanded) {
                    Text("Experiment ID · $id")
                    Text(item.string("instructions"))
                    Text("${item.string("category")} · ages ${item.string("minAge")}–${item.string("maxAge")}")
                    Text("Closes ${displayTime(item.string("deadline"))}")
                    item.steps().forEachIndexed { index, step -> Text("${index+1}. ${step.id.replace('_',' ')} · ${step.seconds}s × ${step.trials}") }
                    if (status == "Active") {
                        val code = item.string("joinCode")
                        Text("Join code · $code")
                        OutlinedButton(onClick = {
                            val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, "Join ${item.string("name")} in AdaptIQ. Enter code $code on the participant phone.")
                            context.startActivity(Intent.createChooser(intent,"Share invitation"))
                        }) { Text("Share invitation") }
                        Field("Existing participant ID", participant, { participant = it })
                        TextButton(enabled = !busy && participant.isNotBlank(), onClick = { update {
                            api.assign(auth,id,mapOf("pseudonymId" to participant.trim())).ensureSuccess()
                            participant = ""; message = "Seat assigned."
                        } }) { Text("Assign participant") }
                    }
                    if (status == "Draft") OutlinedButton(enabled = !busy, onClick = { selected = item; editing = true }) { Text("Edit draft") }
                    TextButton(enabled = !busy, onClick = { update { api.duplicate(auth,id).ensureSuccess() } }) { Text("Duplicate as draft") }
                    val transitions = when (status) {
                        "Draft" -> listOf("Publish" to "Active","Archive" to "Archived")
                        "Active" -> listOf("Pause" to "Paused","Complete" to "Completed","Close" to "Closed")
                        "Paused" -> listOf("Resume" to "Active","Complete" to "Completed","Close" to "Closed")
                        "Closed","Completed" -> listOf("Archive" to "Archived")
                        else -> emptyList()
                    }
                    transitions.forEach { (label, state) ->
                        TextButton(enabled = !busy, onClick = { update { api.changeExperimentStatus(auth,id,mapOf("status" to state)).ensureSuccess() } }) { Text(label) }
                    }
                }
            }
        } }
    }
}

@Composable
internal fun ProtocolEditor(initial: JsonObject?, busy: Boolean, error: String, back: () -> Unit, save: (Map<String, Any>) -> Unit) {
    fun value(key: String, fallback: String = "") = initial?.string(key)?.ifBlank { fallback } ?: fallback
    var name by remember { mutableStateOf(value("name")) }
    var description by remember { mutableStateOf(value("description")) }
    var instructions by remember { mutableStateOf(value("instructions")) }
    var category by remember { mutableStateOf(value("category","ADULT")) }
    var minAge by remember { mutableStateOf(value("minAge","18")) }
    var maxAge by remember { mutableStateOf(value("maxAge","120")) }
    var approval by remember { mutableStateOf(value("ethicsApprovalRef")) }
    var capacity by remember { mutableStateOf(value("capacity","20")) }
    val now = remember { Instant.now().truncatedTo(ChronoUnit.MINUTES) }
    var start by remember { mutableStateOf(value("startsAt",now.toString())) }
    var end by remember { mutableStateOf(value("endsAt",now.plus(7,ChronoUnit.DAYS).toString())) }
    var deadline by remember { mutableStateOf(value("deadline",end)) }
    var practice by remember { mutableStateOf(initial?.get("practice")?.asBoolean ?: true) }
    var random by remember { mutableStateOf(initial?.get("randomized")?.asBoolean ?: false) }
    val steps = remember { mutableStateListOf<ActivityDraft>().apply { addAll(initial?.steps() ?: emptyList()) } }
    var issue by remember { mutableStateOf("") }
    ConsolePage(if (initial == null) "New experiment" else "Edit draft", back) {
        ConsolePanel("Research protocol") {
            Field("Name",name,{name=it}); Field("Description",description,{description=it},false)
            Field("Participant instructions",instructions,{instructions=it},false)
        }
        ConsolePanel("Eligibility") {
            Choices("Category",listOf("ADULT","CHILD","BOTH"),category) {category=it}
            Field("Minimum age",minAge,{minAge=it}); Field("Maximum age",maxAge,{maxAge=it})
            Field("Participant limit",capacity,{capacity=it})
            if (category != "ADULT") Field("Institutional approval reference for minors",approval,{approval=it})
        }
        ConsolePanel("Enrollment window") {
            Text("Use UTC, for example 2026-12-10T10:00:00Z.")
            Field("Opens",start,{start=it}); Field("Ends",end,{end=it}); Field("Deadline",deadline,{deadline=it})
        }
        ConsolePanel("Activity sequence") {
            Text("Practice before recording"); Switch(practice, { practice=it })
            Text("Randomize order per enrollment"); Switch(random,{random=it})
            steps.forEachIndexed { i, step -> key(step.id) {
                HorizontalDivider()
                Text("${i+1}. ${step.id.replace('_',' ')}",style=MaterialTheme.typography.titleSmall)
                Field("Duration in seconds",step.seconds,{steps[i]=step.copy(seconds=it)})
                Field("Trials",step.trials,{steps[i]=step.copy(trials=it)})
                if (step.id in setOf("portrait_runner","landscape_driving","portrait_match"))
                    Choices("Difficulty",listOf("EASY","STANDARD","HARD"),step.difficulty){steps[i]=step.copy(difficulty=it)}
                OutlinedButton(enabled=i>0,onClick={steps.add(i-1,steps.removeAt(i))}) {Text("Move up")}
                TextButton(onClick={steps.removeAt(i)}) {Text("Remove activity")}
            } }
            val remaining = activityIds.filter { id -> steps.none { it.id == id } }
            if (remaining.isNotEmpty()) Choices("Add activity",remaining,"Select"){ steps.add(ActivityDraft(it)) }
        }
        if (issue.isNotBlank() || error.isNotBlank()) Text(listOf(issue,error).filter{it.isNotBlank()}.joinToString("\n"), color=MaterialTheme.colorScheme.error)
        Button(enabled=!busy,onClick={
            try {
                require(name.isNotBlank()) {"Enter an experiment name."}
                val min = minAge.toIntOrNull(); val max = maxAge.toIntOrNull(); val cap = capacity.toIntOrNull()
                require(min != null && max != null && min in 1..120 && max in min..120) {"Age range must be between 1 and 120."}
                require(cap != null && cap in 1..100000) {"Participant limit must be between 1 and 100000."}
                val open=Instant.parse(start.trim()); val close=Instant.parse(end.trim()); val due=Instant.parse(deadline.trim())
                require(close>open && due>=open && due<=close) {"Deadline must fall within the enrollment window."}
                require(steps.isNotEmpty()) {"Select at least one activity."}
                val activities=steps.map {
                    val seconds=it.seconds.toIntOrNull(); val trials=it.trials.toIntOrNull()
                    require(seconds != null && seconds in 1..3600 && trials != null && trials in 1..100) {"Enter 1–3600 seconds and 1–100 trials per activity."}
                    mapOf("activity" to it.id,"durationSeconds" to seconds,"trials" to trials,"difficulty" to it.difficulty)
                }
                issue=""
                save(mapOf("name" to name.trim(),"description" to description,"instructions" to instructions,"category" to category,
                    "minAge" to min,"maxAge" to max,"ethicsApprovalRef" to approval.trim(),"capacity" to cap,"startsAt" to open.toString(),
                    "endsAt" to close.toString(),"deadline" to due.toString(),"randomized" to random,"practice" to practice,"activities" to activities))
            } catch(e:Exception){ issue=e.localizedMessage.orEmpty() }
        },modifier=Modifier.fillMaxWidth()){Text(if(busy) "Saving…" else "Save draft")}
    }
}
