package com.example.adaptiq.sync

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

data class QueuedSession(
    val sessionId: String, val testId: String, val startTime: Long, val endTime: Long?,
    val orientation: String, val deviceModel: String?, val status: String,
    val path: String?, val sensors: String?, val nextBatch: Int
)

class SyncQueueManager(context: Context) : SQLiteOpenHelper(context, "adaptiq_sync_queue.db", null, 2) {
    companion object {
        @Volatile private var instance: SyncQueueManager? = null
        fun getInstance(context: Context) = instance ?: synchronized(this) {
            instance ?: SyncQueueManager(context.applicationContext).also { instance = it }
        }

        fun parseCsvLine(line: String): List<String> {
            val fields = mutableListOf<String>()
            var quoted = false
            var i = 0
            val value = StringBuilder()
            while (i < line.length) {
                when (val ch = line[i]) {
                    '"' -> if (quoted && line.getOrNull(i + 1) == '"') {
                        value.append('"')
                        i++
                    } else quoted = !quoted
                    ',' -> if (quoted) value.append(ch) else {
                        fields.add(value.toString())
                        value.clear()
                    }
                    else -> value.append(ch)
                }
                i++
            }
            require(!quoted) { "Incomplete CSV record" }
            fields.add(value.toString())
            return fields
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE sync_sessions (
            session_id TEXT PRIMARY KEY, test_id TEXT NOT NULL, start_time INTEGER NOT NULL,
            end_time INTEGER, orientation TEXT, device_model TEXT, status TEXT NOT NULL,
            path TEXT, sensors TEXT, next_batch INTEGER NOT NULL DEFAULT 0)""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE sync_sessions ADD COLUMN path TEXT")
            db.execSQL("ALTER TABLE sync_sessions ADD COLUMN sensors TEXT")
            db.execSQL("ALTER TABLE sync_sessions ADD COLUMN next_batch INTEGER NOT NULL DEFAULT 0")
            // Previous versions discarded session credentials. Keep their data on the device.
            db.execSQL("UPDATE sync_sessions SET status = 'LEGACY_LOCAL_ONLY' WHERE status != 'SYNCED'")
        }
    }

    fun registerSessionStart(sessionId: String, testId: String, orientation: String = "portrait",
                             deviceModel: String = android.os.Build.MODEL) {
        val values = ContentValues().apply {
            put("session_id", sessionId)
            put("test_id", testId)
            put("start_time", System.currentTimeMillis())
            put("orientation", orientation)
            put("device_model", deviceModel)
            put("status", "IN_PROGRESS")
        }
        writableDatabase.insertWithOnConflict("sync_sessions", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun seal(sessionId: String, file: File, sensors: String) {
        check(file.isFile && file.length() > 0)
        val values = ContentValues().apply {
            put("path", file.absolutePath)
            put("sensors", sensors)
            put("end_time", System.currentTimeMillis())
            put("status", "PENDING")
        }
        writableDatabase.update("sync_sessions", values, "session_id=? AND status='IN_PROGRESS'", arrayOf(sessionId))
    }

    fun getUploadCandidates() = sessions("status='PENDING' OR (path IS NOT NULL AND status IN ('REVIEW_REQUIRED', 'AUTH_REQUIRED'))")
    fun getAllSessions() = sessions(null)
    private fun sessions(selection: String?): List<QueuedSession> {
        val list = mutableListOf<QueuedSession>()
        readableDatabase.query("sync_sessions", arrayOf("session_id", "test_id", "start_time", "end_time", "orientation",
            "device_model", "status", "path", "sensors", "next_batch"), selection, null, null, null, "start_time DESC").use { c ->
            while (c.moveToNext()) list += QueuedSession(c.getString(0), c.getString(1), c.getLong(2),
                if (c.isNull(3)) null else c.getLong(3), c.getString(4), c.getString(5),
                c.getString(6), c.getString(7), c.getString(8), c.getInt(9))
        }
        return list
    }

    fun acknowledge(sessionId: String, index: Int) {
        writableDatabase.execSQL("UPDATE sync_sessions SET next_batch=? WHERE session_id=? AND next_batch=?",
            arrayOf(index + 1, sessionId, index))
    }

    fun updateSessionStatus(sessionId: String, status: String) {
        writableDatabase.update("sync_sessions", ContentValues().apply { put("status", status) }, "session_id=?", arrayOf(sessionId))
    }
}
