package com.example.adaptiq.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response
import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("upload-recordings", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }

    private class Rejected(val status: Int) : Exception()
    private fun <T> Response<T>.verified(): T {
        if (!isSuccessful) throw Rejected(code())
        return body() ?: throw IllegalStateException("Empty acknowledgement")
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val queue = SyncQueueManager.getInstance(applicationContext)
        val credentials = SessionCredentials(applicationContext)
        var retry = false
        val configured = getDefaultBaseUrl()
        for (session in queue.getUploadCandidates()) {
            if (session.status != "PENDING") {
                if (!replacesStudyOrigin(credentials.server(session.sessionId), configured)) continue
                // Mark pending before verification so an offline retry or process restart can resume.
                queue.updateSessionStatus(session.sessionId, "PENDING")
            }
            try {
                upload(session, queue, credentials)
                queue.updateSessionStatus(session.sessionId, "SYNCED")
                // Keep the latest participant credential for consented repeat enrollment.
                if (!credentials.isCurrent(session.sessionId)) credentials.clear(session.sessionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Rejected) {
                val permanent = when (e.status) {
                    401, 403 -> "AUTH_REQUIRED"
                    404, 409, 400, 413, 422 -> "REVIEW_REQUIRED"
                    else -> null
                }
                if (permanent != null) queue.updateSessionStatus(session.sessionId, permanent) else retry = true
            } catch (e: IllegalArgumentException) {
                queue.updateSessionStatus(session.sessionId, "REVIEW_REQUIRED")
            } catch (e: Exception) {
                retry = true
            }
        }
        if (retry) Result.retry() else Result.success()
    }

    private suspend fun upload(session: QueuedSession, queue: SyncQueueManager, credentials: SessionCredentials) {
        val id = session.sessionId
        val url = credentials.resolvedServer(id) ?: throw Rejected(401)
        val api = AdaptIqHttpClient.createApi(url)
        var access = credentials.access(id) ?: throw Rejected(401)
        suspend fun <T> authorized(call: suspend (String) -> Response<T>): T {
            val first = call("Bearer $access")
            if (first.code() != 401) return first.verified()
            val refresh = credentials.refresh(id) ?: throw Rejected(401)
            access = api.refresh(mapOf("refreshToken" to refresh)).verified()["token"] ?: throw Rejected(401)
            credentials.save(id, access, refresh, url)
            return call("Bearer $access").verified()
        }

        val csv = File(requireNotNull(session.path))
        require(csv.isFile)
        authorized { api.registerSession(it, RegisterSessionRequest(id, session.testId,
            Instant.ofEpochMilli(session.startTime).toString(), session.orientation, session.deviceModel, session.sensors)) }

        var eventCount = 0
        var sampleCount = 0
        var index = 0
        val events = mutableListOf<ActionEventDto>()
        val sensors = mutableListOf<SensorSampleDto>()
        suspend fun sendBatch() {
            if (events.isEmpty() && sensors.isEmpty()) return
            if (index >= session.nextBatch) {
                val receipt = authorized { api.uploadBatch(it, id, UploadBatchRequest(index, events, sensors)) }
                require(receipt.batchIndex == index && receipt.eventsProcessed == events.size && receipt.sensorsProcessed == sensors.size)
                queue.acknowledge(id, index)
            }
            index++
            eventCount += events.size
            sampleCount += sensors.size
            events.clear()
            sensors.clear()
        }
        csv.bufferedReader().use { reader ->
            val header = requireNotNull(reader.readLine())
            require(header.startsWith("Age_Years,Gender,"))
            while (true) {
                val line = reader.readLine() ?: break
                val row = SyncQueueManager.parseCsvLine(line)
                require(row.size >= 25 && row[3] == session.testId && row[4] == id)
                val activity = if (row[6].isBlank() || row[6] == "standard") row[5] else "${row[5]}:${row[6]}"
                val trial = row.getOrNull(28)?.toIntOrNull()
                val difficulty = row.getOrNull(29)?.takeIf { it.isNotBlank() }
                val gameVersion = row.getOrNull(30)?.takeIf { it.isNotBlank() }
                val timestamp = row[9].toLong()
                val elapsed = row[10].toLong()
                if (row[12] == "sensor_sample") {
                    fun number(col: Int): Float? = when (val value = row[col]) {
                        "NA", "" -> null
                        else -> value.toFloat().also { require(it.isFinite()) }
                    }
                    sensors += SensorSampleDto(timestamp, elapsed, activity, number(16), number(17), number(18),
                        number(19), number(20), number(21), number(22), number(23), number(24), trial, difficulty, gameVersion)
                } else {
                    events += ActionEventDto(row[8].toLong(), timestamp, elapsed, activity,
                        row.getOrNull(31) ?: session.orientation, row[11], row[12], row[13], row[7].toInt(),
                        if (row[14] == "NA") -1 else row[14].toLong(), row[15], trial, difficulty, gameVersion)
                }
                if (events.size + sensors.size == 250) sendBatch()
            }
            sendBatch()
        }
        require(eventCount + sampleCount > 0 && index >= session.nextBatch)
        authorized { api.finalizeSession(it, id, FinalizeSessionRequest(
            Instant.ofEpochMilli(requireNotNull(session.endTime)).toString(), sampleCount, eventCount)) }
    }
}
