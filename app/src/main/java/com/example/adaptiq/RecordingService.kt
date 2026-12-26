package com.example.adaptiq

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.example.adaptiq.sync.SyncQueueManager
import com.example.adaptiq.sync.SyncWorker
import java.io.BufferedWriter
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.sqrt

class RecordingService : Service(), SensorEventListener {
    companion object {

        const val ACTION_START = "com.example.adaptiq.START_RECORDING"

        const val ACTION_STOP = "com.example.adaptiq.STOP_RECORDING"

        const val ACTION_UPDATE_EVENT = "com.example.adaptiq.UPDATE_EVENT"

        const val ACTION_LOG_EVENT = "com.example.adaptiq.LOG_EVENT"

        // -----------------------------------------------------
        // EXTRAS
        // -----------------------------------------------------

        const val EXTRA_COMPLETE = "complete"
        const val EXTRA_EXPERIMENT_ID = "experiment_id"
        const val EXTRA_EXPERIMENT_VERSION = "experiment_version"
        const val EXTRA_PROTOCOL_TRIAL = "protocol_trial"
        const val EXTRA_DIFFICULTY = "difficulty"
        const val EXTRA_GAME_VERSION = "game_version"
        const val EXTRA_SESSION_ID = "session_id"

        const val EXTRA_TEST_ID = "test_id"

        const val EXTRA_AGE_YEARS = "age_years"

        const val EXTRA_GENDER = "gender"

        const val EXTRA_SESSION_NAME = "session_name"

        const val EXTRA_ACTIVITY = "activity"

        const val EXTRA_GAME_MODE = "game_mode"

        const val EXTRA_EVENT_LABEL = "event_label"

        const val EXTRA_ORIENTATION = "orientation"

        // Event specific extras
        const val EXTRA_EVENT_ID = "event_id"

        const val EXTRA_EXPECTED_ACTION = "expected_action"

        const val EXTRA_DETECTED_ACTION = "detected_action"

        const val EXTRA_RESULT = "result"

        const val EXTRA_ATTEMPT_ID = "attempt_id"

        const val EXTRA_DURATION = "duration"

        const val EXTRA_TOUCH_INFO = "touch_info"

        // -----------------------------------------------------
        // PREFERENCES
        // -----------------------------------------------------

        const val PREFS_NAME = "adaptiq_recording"

        const val KEY_LAST_CSV = "last_csv"

        // -----------------------------------------------------
        // NOTIFICATION
        // -----------------------------------------------------

        private const val CHANNEL_ID = "AdaptIQRecording"

        private const val NOTIFICATION_ID = 1001

        /**
         * Easy Analysis CSV Header matching Phase 8.4 Specification (Using Age_Years)
         */
        const val EASY_ANALYSIS_HEADER = "Age_Years,Gender,Session_Name,Participant_ID,Session_ID,Activity_Name,Game_Mode,Trial_ID,Event_ID,Timestamp_UTC,Elapsed_Time_ms,Expected_Action,Detected_Action,Outcome,Response_Latency_ms,Touch_Info,acc_x,acc_y,acc_z,gyro_x,gyro_y,gyro_z,proximity,acc_magnitude,gyro_magnitude"

        const val RECORDING_HEADER = EASY_ANALYSIS_HEADER + ",Schema_Version,Experiment_ID,Experiment_Version,Protocol_Trial,Difficulty,Game_Version,Orientation"

        /**
         * Legacy 22-column CSV Header for backward compatibility
         */
        const val LEGACY_CSV_HEADER = "timestamp,elapsed_ms,session_id,test_id,event_id,activity,orientation,expected_action,detected_action,result,attempt_id,duration_ms,touch_info,acc_x,acc_y,acc_z,gyro_x,gyro_y,gyro_z,proximity,acc_magnitude,gyro_magnitude"
    }

    private lateinit var sensorManager: SensorManager
    private lateinit var thread: HandlerThread
    private lateinit var io: Handler
    private var writer: BufferedWriter? = null
    private var file: File? = null
    private var session = ""
    private var participant = ""
    private var age = 0
    private var gender = ""
    private var name = ""
    private var activity = ""
    private var mode = "standard"
    private var orientation = "portrait"
    private var experiment = ""
    private var version = 0
    private var trial = 1
    private var difficulty = ""
    private var gameVersion = ""
    private var segmentStart = 0L
    private var priorElapsed = 0L
    private var sequence = 0L
    private var nextSample = 0L
    private var acc: FloatArray? = null
    private var gyro: FloatArray? = null
    private var accTimestamp = 0L
    private var gyroTimestamp = 0L
    private var proximity: Float? = null

    private val sampler = object : Runnable {
        override fun run() {
            if (writer == null) return
            val now = SystemClock.elapsedRealtimeNanos()
            val a = acc?.takeIf { now - accTimestamp <= 1_000_000_000L }
            val g = gyro?.takeIf { now - gyroTimestamp <= 1_000_000_000L }
            fun magnitude(v: FloatArray?) = v?.let { sqrt(it[0]*it[0] + it[1]*it[1] + it[2]*it[2]) }
            val values = listOf(a?.get(0), a?.get(1), a?.get(2), g?.get(0), g?.get(1), g?.get(2),
                proximity, magnitude(a), magnitude(g)).map { it?.takeIf(Float::isFinite)?.toString() ?: "NA" }
            writeRow(0, "none", "sensor_sample", "none", -1, "", values)
            nextSample += 100
            nextSample = maxOf(nextSample, SystemClock.uptimeMillis() + 1)
            io.postAtTime(this, nextSample)
        }
    }

    override fun onCreate() {
        super.onCreate()
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        thread = HandlerThread("AdaptIQ recording").also { it.start() }
        io = Handler(thread.looper)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Research recording", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) { stopSelfResult(startId); return START_NOT_STICKY }
        if (intent.action == ACTION_START) {
            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Research recording active").setContentText("AdaptIQ is recording this research activity")
                .setSmallIcon(android.R.drawable.ic_menu_compass).setOngoing(true).build()
            startForeground(NOTIFICATION_ID, notification)
        }
        io.post {
            try {
                when (intent.action) {
                    ACTION_START -> startSegment(intent)
                    ACTION_UPDATE_EVENT -> updateLabels(intent)
                    ACTION_LOG_EVENT -> if (writer != null) {
                        updateLabels(intent)
                        writeRow(intent.getIntExtra(EXTRA_ATTEMPT_ID, 1),
                            intent.getStringExtra(EXTRA_EXPECTED_ACTION).orEmpty(),
                            intent.getStringExtra(EXTRA_DETECTED_ACTION).orEmpty(),
                            intent.getStringExtra(EXTRA_RESULT).orEmpty(),
                            intent.getLongExtra(EXTRA_DURATION, -1), intent.getStringExtra(EXTRA_TOUCH_INFO).orEmpty(),
                            List(9) { "NA" })
                    }
                    ACTION_STOP -> {
                        closeSegment()
                        if (intent.getBooleanExtra(EXTRA_COMPLETE, false)) {
                            val id = intent.getStringExtra(EXTRA_SESSION_ID) ?: session
                            val csv = recordingFile(id)
                            if (csv.isFile) {
                                SyncQueueManager.getInstance(this).seal(id, csv, sensorInventory())
                                SyncWorker.schedule(this)
                            }
                        }
                        stopSelfResult(startId)
                    }
                }
            } catch (e: Exception) {
                failRecording()
                stopSelfResult(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun recordingFile(id: String): File {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,128}")))
        val directory = getExternalFilesDir("datasets") ?: File(filesDir, "datasets")
        check(directory.isDirectory || directory.mkdirs())
        return File(directory, "${id}_AdaptIQ.csv")
    }

    private fun startSegment(intent: Intent) {
        val id = requireNotNull(intent.getStringExtra(EXTRA_SESSION_ID))
        val testId = requireNotNull(intent.getStringExtra(EXTRA_TEST_ID))
        if (writer != null) {
            require(session == id && participant == testId)
            updateLabels(intent)
            return
        }
        session = id
        participant = testId
        age = intent.getIntExtra(EXTRA_AGE_YEARS, 0)
        require(age in 1..120)
        gender = intent.getStringExtra(EXTRA_GENDER).orEmpty()
        name = intent.getStringExtra(EXTRA_SESSION_NAME).orEmpty()
        experiment = intent.getStringExtra(EXTRA_EXPERIMENT_ID).orEmpty()
        version = intent.getIntExtra(EXTRA_EXPERIMENT_VERSION, 0)
        updateLabels(intent)
        val target = recordingFile(id)
        file = target
        priorElapsed = 0
        sequence = 0
        val exists = target.exists() && target.length() > 0
        if (exists) restoreTail(target)
        writer = target.outputStreamAppend().bufferedWriter()
        if (!exists) {
            writer!!.appendLine(RECORDING_HEADER)
            writer!!.flush()
        }
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putString(KEY_LAST_CSV, target.absolutePath).apply()
        acc = null
        gyro = null
        proximity = null
        for (type in listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_PROXIMITY)) {
            sensorManager.getDefaultSensor(type)?.let { sensorManager.registerListener(this, it, 100_000, io) }
        }
        segmentStart = SystemClock.elapsedRealtime()
        nextSample = SystemClock.uptimeMillis()
        io.post(sampler)
    }

    private fun File.outputStreamAppend() = java.io.FileOutputStream(this, true)

    private fun restoreTail(target: File) {
        RandomAccessFile(target, "r").use { input ->
            var position = input.length() - 1
            input.seek(position)
            require(input.read() == 10) { "Recording ends with a partial row" }
            while (position > 0) {
                input.seek(position - 1)
                if (input.read() == 10) break
                position--
            }
            input.seek(position)
            val line = requireNotNull(input.readLine())
            if (line == RECORDING_HEADER) return
            val fields = SyncQueueManager.parseCsvLine(line)
            require(fields.size == 32 && fields[3] == participant && fields[4] == session)
            sequence = fields[8].toLong()
            priorElapsed = fields[10].toLong()
        }
    }

    private fun updateLabels(i: Intent) {
        activity = i.getStringExtra(EXTRA_ACTIVITY) ?: activity
        mode = i.getStringExtra(EXTRA_GAME_MODE) ?: mode
        orientation = i.getStringExtra(EXTRA_ORIENTATION) ?: orientation
        trial = i.getIntExtra(EXTRA_PROTOCOL_TRIAL, trial)
        difficulty = i.getStringExtra(EXTRA_DIFFICULTY) ?: difficulty
        gameVersion = i.getStringExtra(EXTRA_GAME_VERSION) ?: gameVersion
    }

    private fun sensorInventory() = listOf("accelerometer" to Sensor.TYPE_ACCELEROMETER,
        "gyroscope" to Sensor.TYPE_GYROSCOPE, "proximity" to Sensor.TYPE_PROXIMITY)
        .joinToString(",") { (label, type) -> "$label=${if (sensorManager.getDefaultSensor(type) == null) "unsupported" else "available"}" }

    private fun writeRow(attempt: Int, expected: String, detected: String, outcome: String,
                         latency: Long, touch: String, sensors: List<String>) {
        val out = writer ?: return
        val elapsed = priorElapsed + SystemClock.elapsedRealtime() - segmentStart
        val fields = listOf(age, gender, name, participant, session, activity, mode, attempt, ++sequence,
            System.currentTimeMillis(), elapsed, expected, detected, outcome, if (latency < 0) "NA" else latency,
            touch) + sensors + listOf(2, experiment, version, trial, difficulty, gameVersion, orientation)
        try {
            out.appendLine(fields.joinToString(",") { value ->
                val text = value.toString().replace('\r', ' ').replace('\n', ' ')
                if (text.any { it == ',' || it == '"' }) "\"" + text.replace("\"", "\"\"") + "\"" else text
            })
            out.flush()
        } catch (e: java.io.IOException) {
            failRecording()
            stopSelf()
        }
    }

    private fun failRecording() {
        runCatching { closeSegment() }
        if (session.isNotBlank()) SyncQueueManager.getInstance(this).updateSessionStatus(session, "RECORDING_ERROR")
    }

    private fun closeSegment() {
        io.removeCallbacks(sampler)
        sensorManager.unregisterListener(this)
        val previous = writer
        writer = null
        previous?.close()
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> { acc = event.values.copyOf(3); accTimestamp = event.timestamp }
            Sensor.TYPE_GYROSCOPE -> { gyro = event.values.copyOf(3); gyroTimestamp = event.timestamp }
            Sensor.TYPE_PROXIMITY -> proximity = event.values[0]
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    override fun onDestroy() {
        io.post { try { closeSegment() } finally { thread.quitSafely() } }
        super.onDestroy()
    }
    override fun onBind(intent: Intent?) : IBinder? = null
}
