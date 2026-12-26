package com.example.adaptiq.admin.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.adaptiq.admin.sync.*
import com.google.gson.JsonObject
import kotlinx.coroutines.launch

@Composable
fun ParticipantListScreen(token: String, sessions: List<AdminSessionDto>, isLoading: Boolean, error: String?,
    refresh: () -> Unit, onBack: () -> Unit) {
    var search by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var age by remember { mutableStateOf("") }
    var experiment by remember { mutableStateOf("") }
    var device by remember { mutableStateOf("") }
    var more by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }
    val selectedId = selected
    if (selectedId != null) {
        val close = { selected = null }
        androidx.activity.compose.BackHandler(onBack = close)
        ParticipantProfile(token, selectedId, close, refresh)
        return
    }
    val matches = remember(sessions,search,category,status,age,experiment,device) {
        sessions.filter { it.testId.contains(search.trim(),true) && (category.isEmpty() || it.participantCategory.equals(category,true)) &&
            (age.isBlank() || it.ageYears?.toString() == age.trim()) && (status.isEmpty() || it.status == status) &&
            (experiment.isBlank() || it.experimentId.orEmpty().contains(experiment.trim(),true)) &&
            (device.isBlank() || it.deviceModel.orEmpty().contains(device.trim(),true)) }.groupBy {it.testId}
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
    TextButton(onClick=onBack){Text("‹  Back")}
    LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item {
            Text("Participants",style=MaterialTheme.typography.headlineMedium)
            Field("Search participant ID",search,{search=it})
            TextButton(onClick={more=!more}){Text(if(more) "Hide filters" else "Filter records")}
            if(more) {
                Choices("Category",listOf("","ADULT","CHILD"),category){category=it}
                Choices("Session status",listOf("")+sessions.map{it.status}.distinct(),status){status=it}
                Field("Age in years",age,{age=it}); Field("Experiment ID",experiment,{experiment=it}); Field("Device model",device,{device=it})
            }
            OutlinedButton(onClick=refresh, enabled=!isLoading){Text("Refresh")}
            if(isLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(error!=null) Text(error,color=MaterialTheme.colorScheme.error)
            if(!isLoading && error==null && matches.isEmpty()) Text("No participants match.")
        }
        items(matches.keys.toList(),key={it}){ id ->
            val group=matches.getValue(id)
            OutlinedCard(onClick={selected=id},modifier=Modifier.fillMaxWidth()){
                Column(Modifier.padding(16.dp)){
                    Text(id,style=MaterialTheme.typography.titleMedium)
                    Text("${group.size} matching sessions · ${group.sumOf { it.count?.sensorSamples?.toLong() ?: 0L }} samples")
                }
            }
        }
    }
    }
}

@Composable
private fun ParticipantProfile(token:String,id:String,back:()->Unit,refresh:()->Unit){
    val auth="Bearer $token"
    val scope=rememberCoroutineScope()
    var profile by remember {mutableStateOf<JsonObject?>(null)}
    var issue by remember {mutableStateOf("")}
    var busy by remember {mutableStateOf(false)}
    var action by remember {mutableStateOf("")}
    var confirm by remember {mutableStateOf("")}
    var reload by remember {mutableIntStateOf(0)}
    LaunchedEffect(id,reload){
        busy=true
        try {
            val response=AdminApiClient.api.profile(auth,id); response.ensureSuccess()
            profile=response.body(); issue=""
        } catch(e:Exception){issue=e.localizedMessage.orEmpty()}
        finally {busy=false}
    }
    ConsolePage("Participant record",back){
        Text(id,style=MaterialTheme.typography.titleMedium)
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(issue.isNotEmpty()) Text(issue,color=MaterialTheme.colorScheme.error)
        profile?.let { person ->
            val withdrawn=person.string("withdrawnAt").isNotBlank()
            ConsolePanel("Enrollment"){
                Text(if(withdrawn) "Withdrawn · ${displayTime(person.string("withdrawnAt"))}" else "Registered · ${displayTime(person.string("createdAt"))}")
                Text("Last upload · ${person.string("lastUpload").takeIf {it.isNotBlank()}?.let(::displayTime) ?: "None received"}")
                person.getAsJsonArray("assignments").forEach { entry ->
                    val study=entry.asJsonObject.getAsJsonObject("experiment"); Text("${study.string("name")} · ${study.string("status")}")
                }
            }
            person.getAsJsonArray("sessions").forEach { entry ->
                val session=entry.asJsonObject
                ConsolePanel(session.string("sessionId")){
                    Text("${displayTime(session.string("startTime"))} · ${session.string("status")}")
                    Text("${session.string("deviceModel").ifBlank{"Unknown device"}} · Android ${session.string("androidVersion").ifBlank{"unknown"}}")
                    val consent=session["consent"]?.takeIf {it.isJsonObject}?.asJsonObject
                    Text(if(consent==null) "Consent record unavailable" else "Consent ${consent.string("consentVersion")} · ${displayTime(consent.string("acceptedAt"))}")
                    val counts=session.getAsJsonObject("_count");Text("${counts.string("sensorSamples")} samples · ${counts.string("events")} interaction events")
                    session["assignedProtocol"]?.takeIf { it.isJsonObject }?.asJsonObject?.getAsJsonArray("activities")?.forEach {
                        val step=it.asJsonObject; Text("${step.string("activity").replace('_',' ')} · ${step.string("trials")} assigned trials")
                    }
                }
            }
            OutlinedButton(enabled=!busy,onClick={action=if(withdrawn) "Delete records" else "Withdraw"; confirm=""}){Text(if(withdrawn) "Delete withdrawn participant’s data" else "Withdraw participant")}
        }
    }
    if(action.isNotEmpty()) AlertDialog(onDismissRequest={action=""},title={Text(action)},text={
        Column {
            Text(if(action=="Withdraw") "Stop future collection for this participant. Existing records are retained." else "Permanently erase this participant’s server records. Super-admin access is required. Enter their full participant ID to confirm.")
            if(action!="Withdraw") Field("Participant ID",confirm,{confirm=it})
        }
    },confirmButton={TextButton(enabled=!busy && (action=="Withdraw" || confirm==id), onClick={
        val erase=action!="Withdraw";action=""
        scope.launch{
            busy=true
            try{
                val result=if(erase) AdminApiClient.api.erase(auth,id) else AdminApiClient.api.withdraw(auth,id)
                result.ensureSuccess()
                refresh(); if(erase) back() else reload++
            }catch(e:Exception){issue=e.localizedMessage.orEmpty()}finally{busy=false}
        }
    }){Text("Confirm")}},dismissButton={TextButton(onClick={action=""}){Text("Cancel")}})
}
