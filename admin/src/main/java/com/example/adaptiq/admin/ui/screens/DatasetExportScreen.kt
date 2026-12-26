package com.example.adaptiq.admin.ui.screens

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.adaptiq.admin.sync.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun DatasetExportScreen(token: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var category by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("all") }
    var experiment by rememberSaveable { mutableStateOf("") }
    var participant by rememberSaveable { mutableStateOf("") }
    var session by rememberSaveable { mutableStateOf("") }
    var device by rememberSaveable { mutableStateOf("") }
    var activity by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf("") }
    var until by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<DatasetPreview?>(null) }
    var lastUri by rememberSaveable { mutableStateOf<String?>(null) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    val auth = "Bearer $token"
    fun filters(): Map<String,String> {
        val result = mutableMapOf("kind" to kind, "category" to category, "experiment" to experiment.trim(),
            "participant" to participant.trim(), "session" to session.trim(), "device" to device.trim(), "activity" to activity.trim())
        if (from.isNotBlank()) result["from"] = LocalDate.parse(from.trim()).atStartOfDay().toInstant(ZoneOffset.UTC).toString()
        if (until.isNotBlank()) result["until"] = LocalDate.parse(until.trim()).plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC).toString()
        return result.filterValues { it.isNotEmpty() }
    }
    LaunchedEffect(kind, category, experiment, participant, session, device, activity, from, until) { preview = null }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { target: Uri? ->
        if (target != null) scope.launch {
            busy = true
            status = "Downloading records…"
            try {
                val query = filters()
                withContext(Dispatchers.IO) {
                    val temporary = File.createTempFile("research-", ".csv", context.cacheDir)
                    try {
                        val response = AdminApiClient.api.csv(auth, query)
                        response.ensureSuccess()
                        requireNotNull(response.body()).use { body ->
                            body.byteStream().use { input -> temporary.outputStream().use { input.copyTo(it) } }
                        }
                        requireNotNull(context.contentResolver.openOutputStream(target, "wt")).use { out ->
                            temporary.inputStream().use { it.copyTo(out) }
                        }
                    } finally { temporary.delete() }
                }
                lastUri = target.toString()
                status = "CSV saved."
            } catch (e: Exception) { status = "Save failed. ${e.localizedMessage}" }
            finally { busy = false }
        }
    }
    ConsolePage("Datasets", onBack) {
        ConsolePanel("Record selection") {
            Choices("Records", listOf("all","sensor","event"), kind) { kind = it }
            Choices("Category", listOf("","ADULT","CHILD"), category) { category = it }
            TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Hide filters" else "More filters") }
            if (advanced) {
                Field("Experiment ID", experiment, { experiment = it })
                Field("Participant ID", participant, { participant = it })
                Field("Session ID", session, { session = it })
                Field("Activity or game ID", activity, { activity = it })
                Field("Device model", device, { device = it })
                Field("From date · UTC · YYYY-MM-DD", from, { from = it })
                Field("Through date · UTC · YYYY-MM-DD", until, { until = it })
            }
        }
        OutlinedButton(enabled = !busy, onClick = {
            scope.launch {
                busy = true
                status = ""
                try {
                    val response = AdminApiClient.api.preview(auth, filters())
                    response.ensureSuccess()
                    preview = response.body()
                } catch (e: Exception) { preview = null; status = e.localizedMessage.orEmpty() }
                finally { busy = false }
            }
        }) { Text("Preview records") }
        preview?.let { data ->
            ConsolePanel("Preview · ${data.rows.size} rows") {
                if (data.rows.isEmpty()) Text("No records match these filters.")
                else Column(Modifier.horizontalScroll(rememberScrollState())) {
                    (listOf(data.columns) + data.rows).forEach { cells ->
                        Row { cells.forEach { Text(it.ifBlank { "—" }, Modifier.width(160.dp).padding(4.dp), maxLines = 3) } }
                        HorizontalDivider()
                    }
                }
                if (data.hasMore) Text("Preview limited to 20 rows. The CSV includes every match.")
            }
        }
        Button(enabled = !busy, onClick = {
            runCatching { filters(); save.launch("AdaptIQ-records.csv") }.onFailure { status = "Check the date format. ${it.localizedMessage}" }
        }, modifier = Modifier.fillMaxWidth()) { Text("Save CSV") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotEmpty()) Text(status)
        lastUri?.let { saved ->
            OutlinedButton(onClick = {
                val uri = Uri.parse(saved)
                val intent = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri)
                intent.clipData = ClipData.newRawUri("Research CSV", uri)
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                runCatching { context.startActivity(Intent.createChooser(intent, "Share research CSV")) }
                    .onFailure { status = it.localizedMessage.orEmpty() }
            }) { Text("Share saved CSV") }
        }
    }
}
