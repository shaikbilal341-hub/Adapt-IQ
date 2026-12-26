package com.example.adaptiq

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.foundation.verticalScroll
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.adaptiq.data.*
import com.example.adaptiq.sync.*
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.screens.*
import com.example.adaptiq.ui.theme.AdaptIQTheme
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

enum class Screen {
    PRIVACY_INFO, HOME, DEMOGRAPHICS, CONDUCT_SESSION,
    PREVIOUS_SESSIONS, AVAILABLE_ACTIONS, SESSION_COMPLETION, TASK_INTRO, ACTIVITY, TASK_RESULT
}

internal fun participantEntry(hasSession: Boolean, consent: Boolean) =
    if (hasSession && consent) Screen.CONDUCT_SESSION else Screen.DEMOGRAPHICS

private val activityTitles = mapOf(
    "early_bubbles_v1" to "Pop the bubble", "early_roll_v1" to "Roll the ball", "early_shapes_v1" to "Match the shape",
    "holding_phone" to "Hold the phone", "tap_precision" to "Tap precision",
    "reaction_time" to "Reaction time", "typing" to "Typing", "gestures" to "Gestures",
    "scrolling" to "Scrolling", "drag_drop" to "Drag and drop", "target_tracking" to "Track a target",
    "slider_control" to "Slider control", "visual_search" to "Visual search", "navigation" to "Navigation",
    "multi_touch" to "Multi-touch", "mixed_interaction" to "Mixed interaction",
    "portrait_match" to "Pattern match", "portrait_runner" to "Portrait runner", "landscape_driving" to "Landscape driving"
)

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("participant_workspace_v2", MODE_PRIVATE) }
    private var session by mutableStateOf<EnrolledSession?>(null)
    private var screen by mutableStateOf(Screen.DEMOGRAPHICS)
    private var preview by mutableStateOf<AssignedExperiment?>(null)
    private var confirmJoining by mutableStateOf<(() -> Unit)?>(null)
    private var selectedActivity by mutableStateOf<String?>(null)
    private var infoReturn = Screen.DEMOGRAPHICS
    private var settingsReturn = Screen.DEMOGRAPHICS
    private var privateCode by mutableStateOf("")
    private var formVersion by mutableIntStateOf(0)
    private var joining by mutableStateOf(false)
    private var enrollmentError by mutableStateOf<String?>(null)
    private var recording by mutableStateOf(false)
    private var gameOutcome by mutableStateOf("")
    private var taskResult by mutableStateOf("")
    private var trial by mutableIntStateOf(1)
    private var deadlineStarted by mutableLongStateOf(0L)
    private var connectivity by mutableStateOf("Connection has not been checked")
    private var address by mutableStateOf("")
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val savedAddress = prefs.getString("address", null)
        val configuredAddress = getDefaultBaseUrl()
        val selectedAddress = participantServer(savedAddress, configuredAddress)
        runCatching { AdaptIqHttpClient.setServerUrl(selectedAddress) }
            .onFailure { AdaptIqHttpClient.setServerUrl(configuredAddress) }
        if (savedAddress != null && savedAddress != AdaptIqHttpClient.baseUrl)
            prefs.edit().putString("address", AdaptIqHttpClient.baseUrl).apply()
        address = AdaptIqHttpClient.baseUrl
        session = prefs.getString("session", null)?.let { runCatching { Gson().fromJson(it, EnrolledSession::class.java) }.getOrNull() }
        screen = participantEntry(session != null, ConsentManager.isConsentAccepted(this))
        // A recreated activity cannot reconstruct stimulus timing. Pause an interrupted trial.
        if (prefs.getBoolean("recording", false)) stopRecording(complete = false)
        SyncWorker.schedule(this)
        setContent {
            AdaptIQTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ParticipantWorkspace()
                }
            }
        }
    }

    private fun save(value: EnrolledSession?) {
        session = value
        prefs.edit().putString("session", value?.let { Gson().toJson(it) }).apply()
    }

    private fun back() {
        if (joining) return
        screen = when (screen) {
            Screen.TASK_RESULT, Screen.TASK_INTRO -> Screen.CONDUCT_SESSION
            Screen.ACTIVITY -> {
                if (recording) selectedActivity?.let { id ->
                    val mode = when (id) { "portrait_runner" -> "runner"; "landscape_driving" -> "driving"; "portrait_match" -> "match"; else -> "standard" }
                    logEvent(id, "finish_task", "left_activity", "interrupted", trial,
                        (SystemClock.elapsedRealtime() - deadlineStarted).coerceAtLeast(0), "", mode)
                }
                stopRecording(false)
                Screen.CONDUCT_SESSION
            }
            Screen.DEMOGRAPHICS -> if (session != null) Screen.HOME else Screen.DEMOGRAPHICS
            Screen.PRIVACY_INFO -> infoReturn
            Screen.AVAILABLE_ACTIONS -> settingsReturn
            Screen.CONDUCT_SESSION -> Screen.HOME
            Screen.HOME -> screen
            else -> if (ConsentManager.isConsentAccepted(this)) Screen.HOME else Screen.DEMOGRAPHICS
        }
    }

    @Composable
    private fun ParticipantWorkspace() {
        val formState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        val enrolled = session
        BackHandler(screen != Screen.HOME && (screen != Screen.DEMOGRAPHICS || enrolled != null || joining)) { back() }
        var queue by remember { mutableStateOf(emptyList<QueuedSession>()) }
        LaunchedEffect(screen, enrolled?.sessionId) {
            if (screen in listOf(Screen.HOME, Screen.PREVIOUS_SESSIONS, Screen.SESSION_COMPLETION, Screen.AVAILABLE_ACTIONS)) {
                while (true) {
                    queue = withContext(Dispatchers.IO) { SyncQueueManager.getInstance(this@MainActivity).getAllSessions() }
                    delay(3000)
                }
            }
        }
        val currentRow = queue.find { it.sessionId == enrolled?.sessionId }
        val transfer = when (currentRow?.status) {
            "SYNCED" -> "Upload confirmed"
            "COMPLETED", "PENDING_UPLOAD", "PENDING" -> "Awaiting upload"
            "AUTH_REQUIRED" -> "Upload needs authentication"
            null -> "Upload status unavailable"
            else -> "Transfer status: ${currentRow.status.lowercase().replace('_', ' ')}"
        }
        preview?.let { study ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { preview = null; confirmJoining = null },
                title = { androidx.compose.material3.Text(study.name) },
                text = {
                    val scroll = androidx.compose.foundation.rememberScrollState()
                    androidx.compose.material3.Text(
                        study.instructions + "\n\n" + study.activities.joinToString("\n") {
                            "${activityTitles[it.activity] ?: it.activity} · ${it.trials} × ${it.durationSeconds}s"
                        }, modifier = androidx.compose.ui.Modifier.verticalScroll(scroll))
                },
                confirmButton = { androidx.compose.material3.TextButton(onClick = {
                    val proceed = confirmJoining
                    preview = null
                    confirmJoining = null
                    proceed?.invoke()
                }) { androidx.compose.material3.Text("Join study") } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = {
                    preview = null
                    confirmJoining = null
                }) { androidx.compose.material3.Text("Cancel") } }
            )
        }
        when (screen) {
            Screen.PRIVACY_INFO -> PrivacyStudyInfoScreen(onBack = ::back)
            Screen.HOME -> MainDashboardScreen(enrolled, transfer, onConductSession = {
                screen = when {
                    enrolled == null -> Screen.DEMOGRAPHICS
                    enrolled.nextActivity == null -> Screen.SESSION_COMPLETION
                    else -> Screen.CONDUCT_SESSION
                }
            }, onPreviousSessions = { screen = Screen.PREVIOUS_SESSIONS }, onAvailableActions = { settingsReturn = Screen.HOME; screen = Screen.AVAILABLE_ACTIONS },
                onRepeat = if (enrolled != null && enrolled.nextActivity == null && currentRow?.status == "SYNCED") {
                    { enrollmentError = null; privateCode = ""; formVersion++; screen = Screen.DEMOGRAPHICS }
                } else null)
            Screen.DEMOGRAPHICS -> formState.SaveableStateProvider(formVersion) {
                DemographicsScreen(showAgePlan = privateCode.isBlank(), onContinue = submit@{ age, gender ->
                    if (address == "https://research.example.invalid/") {
                        enrollmentError = "Open Server settings and enter the current research server address."
                        return@submit
                    }
                    val category = if (age < 18) "CHILD" else "ADULT"
                    ConsentManager.setConsentAccepted(this, true, age < 18)
                    if (privateCode.isBlank()) join(age, gender, category, standardCatalogId(age))
                    else review(age, gender, category, privateCode)
                }, submitting = joining, enrollmentError = enrollmentError,
                    onSettings = { settingsReturn = Screen.DEMOGRAPHICS; screen = Screen.AVAILABLE_ACTIONS }
                        .takeUnless { address == PILOT_STUDY_SERVER && enrollmentError == null },
                    onPrivacy = { infoReturn = Screen.DEMOGRAPHICS; screen = Screen.PRIVACY_INFO })
            }
            Screen.CONDUCT_SESSION -> enrolled?.let { s ->
                ConductSessionScreen(s.experiment.activities.map { a ->
                    ActivityItem(a.activity, activityTitles[a.activity] ?: a.activity, when {
                        a.activity in s.skipped.orEmpty() -> ActivityStatus.SKIPPED
                        a.activity in s.completed -> ActivityStatus.COMPLETED
                        (s.gameTrials[a.activity] ?: 0) > 0 -> ActivityStatus.IN_PROGRESS
                        else -> ActivityStatus.NOT_STARTED
                    }, available = s.canOpen(a))
                }, s.experiment.instructions.ifBlank { "Open the next assigned activity." },
                    onSelectActivity = { id -> s.experiment.activities.find { it.activity == id }?.let { openTask(s, it) } },
                    onViewCompletion = { screen = Screen.SESSION_COMPLETION }, onOptions = { screen = Screen.HOME })
            }
            Screen.TASK_INTRO -> enrolled?.let { s ->
                val a = s.experiment.activities.firstOrNull { it.activity == selectedActivity } ?: return@let
                AdaptIQScreenContainer(scrollable = true) {
                    AdaptIQSectionHeader(activityTitles[a.activity] ?: a.activity, activityGuide[a.activity])
                    AdaptIQSurfaceCard {
                        androidx.compose.material3.Text("${a.trials} " + if (a.trials == 1) "trial" else "trials")
                        androidx.compose.material3.Text(if (a.activity == "holding_phone") "${a.durationSeconds} seconds per trial"
                            else "Up to ${a.durationSeconds} seconds per trial")
                    }
                    AdaptIQPrimaryButton("Start", { screen = Screen.ACTIVITY })
                    AdaptIQOutlinedButton("Activity list", { screen = Screen.CONDUCT_SESSION })
                }
            }
            Screen.TASK_RESULT -> enrolled?.let { s ->
                AdaptIQScreenContainer(scrollable = true) {
                    AdaptIQSectionHeader(taskResult, s.progressLabel())
                    if (gameOutcome.isNotBlank()) androidx.compose.material3.Text(gameOutcome)
                    val next = s.experiment.activities.firstOrNull { it.activity == selectedActivity && !s.isResolved(it.activity) } ?: s.nextActivity
                    if (next != null) {
                        val gameTrial = (s.gameTrials[next.activity] ?: 0) + 1
                        val label = if (gameTrial > 1) "Next trial · $gameTrial of ${next.trials}"
                            else "Next activity · ${activityTitles[next.activity] ?: next.activity}"
                        AdaptIQPrimaryButton(label, onClick = {
                            openTask(s, next)
                        })
                    } else {
                        AdaptIQPrimaryButton("View session summary", { screen = Screen.SESSION_COMPLETION })
                    }
                    AdaptIQOutlinedButton("Activity list", { screen = Screen.CONDUCT_SESSION })
                }
            }
            Screen.ACTIVITY -> enrolled?.experiment?.activities?.firstOrNull { it.activity == selectedActivity }?.let { AssignedTask(enrolled, it) }
            Screen.SESSION_COMPLETION -> enrolled?.let { s ->
                var csv by remember(s.sessionId) { mutableStateOf<File?>(null) }
                LaunchedEffect(s.sessionId, currentRow?.status) { csv = withContext(Dispatchers.IO) { sessionCsv(s.sessionId) } }
                SessionCompletionScreen(s, transfer, csv, ::shareFile, ::back)
            }
            Screen.PREVIOUS_SESSIONS -> {
                var rows by remember { mutableStateOf(emptyList<SessionHistoryRecord>()) }
                LaunchedEffect(queue, enrolled) {
                    rows = withContext(Dispatchers.IO) {
                        queue.filter { it.testId == enrolled?.participantId }.sortedByDescending { it.startTime }.map {
                            SessionHistoryRecord(it.sessionId, it.testId, DateFormat.getDateTimeInstance().format(Date(it.startTime)),
                                it.status, if (it.sessionId == enrolled?.sessionId) "${enrolled.completed.size} assigned activities completed" else "Previous study session",
                                it.status, sessionCsv(it.sessionId), 0)
                        }
                    }
                }
                PreviousSessionsScreen(rows, ::shareFile, { SyncWorker.schedule(this) }, ::back)
            }
            Screen.AVAILABLE_ACTIONS -> AvailableActionsScreen(isSessionActive = enrolled?.nextActivity != null,
                serverAddress = address, pendingSyncCount = queue.count { it.testId == enrolled?.participantId && it.status in setOf("COMPLETED", "PENDING_UPLOAD", "PENDING") },
                connectivity = connectivity, onChangeAddress = ::changeAddress, onViewPrivacy = { infoReturn = Screen.AVAILABLE_ACTIONS; screen = Screen.PRIVACY_INFO },
                onTriggerSync = { SyncWorker.schedule(this); toast("Upload retry scheduled") }, onTestConnectivity = ::checkHealth,
                onResetSession = {
                    stopRecording(false)
                    val credentials = SessionCredentials(this)
                    credentials.setCurrent(null)
                    if (currentRow?.status == "SYNCED") credentials.clear(currentRow.sessionId)
                    save(null)
                    ConsentManager.setConsentAccepted(this, false)
                    privateCode = ""
                    enrollmentError = null
                    formVersion++
                    screen = Screen.DEMOGRAPHICS
                }, onBack = ::back, invitation = if (settingsReturn == Screen.DEMOGRAPHICS) privateCode else null,
                onInvitationChange = { privateCode = it.trim(); enrollmentError = null })
        }
    }

    private fun openTask(s: EnrolledSession, a: AssignedActivity) {
        if (!s.canOpen(a)) return
        selectedActivity = a.activity
        trial = (s.gameTrials[a.activity] ?: 0) + 1
        screen = if (a.activity in setOf("portrait_runner", "landscape_driving", "portrait_match") || s.experiment.practice)
            Screen.ACTIVITY else Screen.TASK_INTRO
    }

    @Composable
    private fun AssignedTask(s: EnrolledSession, a: AssignedActivity) {
        val game = when (a.activity) {
            "portrait_runner" -> GamingMode.RUNNER
            "landscape_driving" -> GamingMode.DRIVING
            else -> null
        }
        val start = { startRecording(s, a, game) }
        val isGame = game != null || a.activity == "portrait_match"
        val finish = { finishActivity(s, a, isGame) }
        val log: (String, String, String, Int, Long, String) -> Unit = { exp, det, res, attempt, latency, detail ->
            if (isGame && exp == "complete_trial" && det == "completed_trial") {
                gameOutcome = detail.split(",").joinToString(" · ") { field ->
                    val label = field.substringBefore("=").replaceFirstChar { it.uppercase() }
                    "$label ${field.substringAfter("=", "")}".trim()
                }
            }
            logEvent(a.activity, exp, det, res, attempt, latency, detail, game?.name?.lowercase() ?: if (a.activity == "portrait_match") "match" else "standard")
        }
        LaunchedEffect(recording, deadlineStarted, a.activity) {
            if (recording && !isGame && a.activity != "holding_phone") {
                delay((deadlineStarted + a.durationSeconds * 1000L - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                if (recording && screen == Screen.ACTIVITY) {
                    log("finish_task", "time_limit", "incomplete", trial, a.durationSeconds * 1000L, "")
                    stopRecording(false)
                    screen = Screen.CONDUCT_SESSION
                    toast("Time limit reached. This activity is incomplete.")
                }
            }
        }
        CompositionLocalProvider(LocalResearchProtocol provides ActivityProtocol(
            practiceEnabled = s.experiment.practice, trials = a.trials, durationSeconds = a.durationSeconds,
            onOfficialStart = start, difficulty = a.difficulty, onTrialChanged = { number ->
                if (number != trial) {
                    trial = number
                    deadlineStarted = SystemClock.elapsedRealtime()
                    if (recording) startService(Intent(this, RecordingService::class.java).apply {
                        action = RecordingService.ACTION_UPDATE_EVENT
                        putExtra(RecordingService.EXTRA_PROTOCOL_TRIAL, number)
                    })
                }
            }
        )) {
            when (a.activity) {
                in earlyActivityIds -> EarlyPlayScreen(a.activity, log, finish,
                    onSkip = { finishActivity(s, a, game = false, skipped = true) }, onBack = ::back)
                "holding_phone" -> HoldingThePhoneActivityScreen(log, finish, ::back)
                "tap_precision" -> TapPrecisionActivityScreen(log, finish, ::back)
                "reaction_time" -> ReactionTimeActivityScreen(log, finish, ::back)
                "typing" -> TypingActivityScreen(s.participantId, log, finish, ::back)
                "gestures" -> GestureActivityScreen(log, finish, ::back)
                "scrolling" -> ScrollingActivityScreen(log, finish, ::back)
                "drag_drop" -> DragAndDropActivityScreen(log, finish, ::back)
                "target_tracking" -> TargetTrackingActivityScreen(log, finish, ::back)
                "slider_control" -> SliderControlActivityScreen(log, finish, ::back)
                "visual_search" -> VisualSearchActivityScreen(log, finish, ::back)
                "navigation" -> NavigationTaskActivityScreen(log, finish, ::back)
                "multi_touch" -> MultiTouchActivityScreen(log, finish, ::back)
                "mixed_interaction" -> MixedInteractionScreen(log, finish, ::back)
                "portrait_match" -> PortraitMatchGame(a.durationSeconds, a.difficulty ?: "STANDARD",
                    s.experiment.practice, start, log, finish, ::back)
                else -> if (game != null) GamingActivityScreen(
                    initialGameMode = game, durationSeconds = a.durationSeconds,
                    difficulty = a.difficulty ?: "STANDARD", practiceEnabled = s.experiment.practice,
                    onOfficialStart = start, onLogEvent = { exp, det, res, attempt, latency, detail, _ ->
                        log(exp, det, res, attempt, latency, detail)
                    }, onActivityCompleted = { if (it.equals(game.name, true)) finish() }, onBack = ::back
                )
            }
        }
    }

    private fun review(age: Int, gender: String, category: String, code: String) {
        if (joining) return
        joining = true
        enrollmentError = null
        lifecycleScope.launch {
            try {
                val response = AdaptIqHttpClient.api.previewExperiment(mapOf("ageYears" to age, "joinCode" to code))
                val study = response.body()
                if (study == null || !response.isSuccessful) {
                    enrollmentError = "Check the invitation code, age and enrollment dates."
                } else {
                    preview = study
                    confirmJoining = { join(age, gender, category, code) }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { enrollmentError = "Unable to load the study. Check your connection and server address." }
            finally { joining = false }
        }
    }

    private fun join(age: Int, gender: String, category: String, code: String) {
        if (joining || session?.nextActivity != null) return
        val guardian = ConsentManager.hasGuardianConsent(this)
        if (!ConsentManager.isConsentAccepted(this) || (age < 18) != guardian) {
            screen = Screen.DEMOGRAPHICS
            return
        }
        joining = true
        enrollmentError = null
        lifecycleScope.launch {
            try {
                val previous = session
                val credentials = SessionCredentials(this@MainActivity)
                val api = AdaptIqHttpClient.api
                val authorization = previous?.let {
                    check(credentials.resolvedServer(it.sessionId) == AdaptIqHttpClient.baseUrl) {
                        "Verify the original study server in settings before reusing your ID."
                    }
                    val refresh = credentials.refresh(it.sessionId) ?: error("This ID needs a new invitation.")
                    val token = api.refresh(mapOf("refreshToken" to refresh)).body()?.get("token")
                        ?: error("This ID has expired or been withdrawn. Contact your researcher.")
                    "Bearer $token"
                }
                val response = api.startParticipantSession(
                    ParticipantSessionStartRequest(category, "UNSPECIFIED", "", Build.MODEL, age, gender, code, true, guardian,
                        androidVersion = Build.VERSION.RELEASE, devicePseudonym = installationId()), authorization)
                val body = response.body()
                if (!response.isSuccessful || body == null) {
                    enrollmentError = when (response.code()) {
                        409, 403 -> when {
                            code == EARLY_PLAY_CODE -> "Early play is unavailable. Ask the researcher to check the server update and under-5 enrollment."
                            code != standardCatalogId(age) -> "This private study is unavailable for your age."
                            age < 18 -> "The under-18 activity catalog is unavailable. Ask the researcher to check enrollment and study approval."
                            else -> "The activity catalog is unavailable. Ask the researcher to enable Standard activities on this server."
                        }
                        429 -> "Too many enrollment attempts. Try again later."
                        else -> "Enrollment failed (HTTP ${response.code()}). Check the research server in Server settings."
                    }
                    return@launch
                }
                val experiment = body.experiment ?: error("The server returned no experiment.")
                val activities = experiment.activities.flatMap {
                    if (it.activity == "gaming") listOf(it.copy(activity = "portrait_runner"), it.copy(activity = "landscape_driving"))
                    else listOf(it)
                }
                require(activities.isNotEmpty() && activities.all { it.activity in activityTitles && it.trials > 0 && it.durationSeconds > 0 }
                    && activities.distinctBy { it.activity }.size == activities.size) { "This protocol contains unsupported activities." }
                val value = EnrolledSession(body.sessionId, body.testId, age, gender, experiment.copy(activities = activities))
                withContext(Dispatchers.IO) {
                    credentials.save(body.sessionId, body.token, body.refreshToken)
                    credentials.setCurrent(body.sessionId)
                    SyncQueueManager.getInstance(this@MainActivity).registerSessionStart(body.sessionId, body.testId, orientation(), Build.MODEL)
                }
                save(value)
                previous?.let { credentials.clear(it.sessionId) }
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                screen = Screen.CONDUCT_SESSION
            } catch (e: CancellationException) { throw e }
            catch (e: java.io.IOException) {
                enrollmentError = "Could not connect to your study. Check your internet connection and tap Show activities again."
            }
            catch (e: Exception) { enrollmentError = e.message ?: "Could not save the enrollment." }
            finally { joining = false }
        }
    }

    private fun installationId(): String {
        prefs.getString("device", null)?.let { return it }
        return java.util.UUID.randomUUID().toString().also { prefs.edit().putString("device", it).apply() }
    }

    private fun orientation() = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) "landscape" else "portrait"

    private fun startRecording(s: EnrolledSession, a: AssignedActivity, game: GamingMode?) {
        if (screen != Screen.ACTIVITY || recording || session?.sessionId != s.sessionId) return
        gameOutcome = ""
        val intent = Intent(this, RecordingService::class.java).apply {
            action = RecordingService.ACTION_START
            putExtra(RecordingService.EXTRA_TEST_ID, s.participantId)
            putExtra(RecordingService.EXTRA_SESSION_ID, s.sessionId)
            putExtra(RecordingService.EXTRA_AGE_YEARS, s.age)
            putExtra(RecordingService.EXTRA_GENDER, s.gender)
            putExtra(RecordingService.EXTRA_SESSION_NAME, s.experiment.name)
            putExtra(RecordingService.EXTRA_EXPERIMENT_ID, s.experiment.id)
            putExtra(RecordingService.EXTRA_EXPERIMENT_VERSION, s.experiment.version)
            putExtra(RecordingService.EXTRA_ACTIVITY, a.activity)
            putExtra(RecordingService.EXTRA_GAME_MODE, game?.name?.lowercase() ?: if (a.activity == "portrait_match") "match" else "standard")
            putExtra(RecordingService.EXTRA_PROTOCOL_TRIAL, trial)
            putExtra(RecordingService.EXTRA_ORIENTATION, orientation())
            putExtra(RecordingService.EXTRA_DIFFICULTY, a.difficulty)
            if (game != null || a.activity == "portrait_match") putExtra(RecordingService.EXTRA_GAME_VERSION, if (game != null) MOTION_GAME_VERSION else "1")
        }
        ContextCompat.startForegroundService(this, intent)
        deadlineStarted = SystemClock.elapsedRealtime()
        recording = true
        prefs.edit().putBoolean("recording", true).apply()
    }

    private fun stopRecording(complete: Boolean) {
        val id = session?.sessionId ?: return
        if (recording || prefs.getBoolean("recording", false) || complete) {
            startService(Intent(this, RecordingService::class.java).apply {
                action = RecordingService.ACTION_STOP
                putExtra(RecordingService.EXTRA_SESSION_ID, id)
                putExtra(RecordingService.EXTRA_COMPLETE, complete)
            })
        }
        recording = false
        prefs.edit().putBoolean("recording", false).apply()
    }

    private fun finishActivity(s: EnrolledSession, a: AssignedActivity, game: Boolean, skipped: Boolean = false) {
        if (!recording || screen != Screen.ACTIVITY || session?.sessionId != s.sessionId || selectedActivity != a.activity || s.isResolved(a.activity)) return
        val gameCount = (s.gameTrials[a.activity] ?: 0) + 1
        val completed = !game || gameCount >= a.trials
        val updated = s.copy(completed = if (completed && !skipped) s.completed + a.activity else s.completed,
            skipped = if (skipped) s.skipped.orEmpty() + a.activity else s.skipped,
            gameTrials = if (game) s.gameTrials + (a.activity to gameCount) else s.gameTrials)
        logEvent(a.activity, "finish_trial", when { skipped -> "activity_skipped"; completed -> "activity_completed"; else -> "trial_completed" },
            if (skipped) "skipped" else "successful", trial, 0, if (skipped) "source=caregiver" else "", if (game) (when (a.activity) { "portrait_runner" -> "runner"; "portrait_match" -> "match"; else -> "driving" }) else "standard")
        save(updated)
        stopRecording(updated.nextActivity == null)
        taskResult = if (skipped) "Skipped · ${activityTitles[a.activity]}" else if (completed) "Done · ${activityTitles[a.activity]}" else "Trial $gameCount of ${a.trials} done"
        screen = Screen.TASK_RESULT
    }

    private fun logEvent(activity: String, expected: String, detected: String, result: String,
                         attempt: Int, latency: Long, detail: String, mode: String) {
        if (!recording || screen != Screen.ACTIVITY) return
        startService(Intent(this, RecordingService::class.java).apply {
            action = RecordingService.ACTION_LOG_EVENT
            putExtra(RecordingService.EXTRA_ACTIVITY, activity)
            putExtra(RecordingService.EXTRA_EXPECTED_ACTION, expected)
            putExtra(RecordingService.EXTRA_DETECTED_ACTION, detected)
            putExtra(RecordingService.EXTRA_RESULT, result)
            putExtra(RecordingService.EXTRA_ATTEMPT_ID, attempt)
            putExtra(RecordingService.EXTRA_DURATION, latency)
            putExtra(RecordingService.EXTRA_TOUCH_INFO, detail)
            putExtra(RecordingService.EXTRA_GAME_MODE, mode)
            putExtra(RecordingService.EXTRA_ORIENTATION, orientation())
        })
    }

    private fun changeAddress(url: String) {
        runCatching {
            val safe = validateProductionEndpoint(url)
            val origin = java.net.URI(safe)
            require(origin.rawUserInfo == null && origin.rawQuery == null && origin.rawFragment == null)
            AdaptIqHttpClient.setServerUrl(safe)
            prefs.edit().putString("address", safe).apply()
            address = safe
            enrollmentError = null
            connectivity = "Verifying saved sessions…"
            lifecycleScope.launch {
                val outstanding = withContext(Dispatchers.IO) {
                    val credentials = SessionCredentials(this@MainActivity)
                    val queue = SyncQueueManager.getInstance(this@MainActivity)
                    queue.getAllSessions().filter { credentials.isCurrent(it.sessionId) || it.status in setOf("IN_PROGRESS","PENDING","AUTH_REQUIRED","REVIEW_REQUIRED") }
                        .count { row ->
                            if (credentials.server(row.sessionId) == safe) return@count false
                            val verified = try { credentials.verifyReplacement(row.sessionId, safe) }
                                catch (error: CancellationException) { throw error }
                                catch (_: Exception) { false }
                            if (verified && row.status in setOf("AUTH_REQUIRED", "REVIEW_REQUIRED")) queue.updateSessionStatus(row.sessionId,"PENDING")
                            !verified
                        }
                }
                connectivity = if (outstanding == 0) "Address saved" else "$outstanding saved session(s) could not verify the new server."
                SyncWorker.schedule(this@MainActivity)
            }
        }.onFailure { toast("Enter a public HTTPS research server address.") }
    }

    private fun checkHealth() {
        lifecycleScope.launch {
            connectivity = "Checking connection…"
            connectivity = try {
                if (AdaptIqHttpClient.api.health().isSuccessful) "Research server reachable" else "Server health check failed"
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { "Server unavailable" }
        }
    }

    private fun sessionCsv(id: String): File? {
        val directory = getExternalFilesDir("datasets") ?: File(filesDir, "datasets")
        return directory.listFiles()?.filter { it.isFile && it.extension.equals("csv", true) }
            ?.sortedByDescending { it.lastModified() }?.firstOrNull { file ->
                runCatching {
                    file.bufferedReader().use { reader ->
                        val headers = SyncQueueManager.parseCsvLine(reader.readLine() ?: return@use false)
                        val values = SyncQueueManager.parseCsvLine(reader.readLine() ?: return@use false)
                        values.getOrNull(headers.indexOfFirst { it.equals("Session_ID", true) }) == id
                    }
                }.getOrDefault(false)
            }
    }

    private fun shareFile(file: File) {
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Share session data"))
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
