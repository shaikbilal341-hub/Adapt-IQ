package com.example.adaptiq.admin.sync

import com.example.adaptiq.admin.BuildConfig
import com.example.adaptiq.admin.auth.AdminAuthManager
import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import java.util.concurrent.TimeUnit
import retrofit2.http.*
import okhttp3.ResponseBody
import retrofit2.Call

data class AdminLoginRequest(
    @SerializedName("email") val email: String,
    @SerializedName("password") val password: String
)

data class AdminLoginResponse(
    @SerializedName("token") val token: String,
    val refreshToken: String?,
    @SerializedName("role") val role: String,
    @SerializedName("email") val email: String
)

data class AdminSessionDto(
    val experimentId: String?, val ageYears: Int?, val participantCategory: String?,
    @SerializedName("sessionId") val sessionId: String,
    @SerializedName("testId") val testId: String,
    @SerializedName("startTime") val startTime: String,
    @SerializedName("endTime") val endTime: String?,
    @SerializedName("orientation") val orientation: String,
    @SerializedName("deviceModel") val deviceModel: String?,
    @SerializedName("status") val status: String,
    @SerializedName("_count") val count: SessionCountDto?
)

data class SessionCountDto(
    @SerializedName("events") val events: Int,
    @SerializedName("sensorSamples") val sensorSamples: Int
)

data class ActionEventDetailDto(
    @SerializedName("eventId") val eventId: Long,
    @SerializedName("timestamp") val timestamp: Long,
    @SerializedName("elapsedMs") val elapsedMs: Long,
    @SerializedName("activity") val activity: String,
    @SerializedName("orientation") val orientation: String,
    @SerializedName("expectedAction") val expectedAction: String,
    @SerializedName("detectedAction") val detectedAction: String,
    @SerializedName("result") val result: String,
    @SerializedName("attemptId") val attemptId: Int,
    @SerializedName("durationMs") val durationMs: Long,
    @SerializedName("touchInfo") val touchInfo: String?
)

data class SensorSampleDetailDto(
    @SerializedName("timestamp") val timestamp: Long,
    @SerializedName("elapsedMs") val elapsedMs: Long,
    @SerializedName("activity") val activity: String,
    @SerializedName("accX") val accX: Float,
    @SerializedName("accY") val accY: Float,
    @SerializedName("accZ") val accZ: Float,
    @SerializedName("gyroX") val gyroX: Float,
    @SerializedName("gyroY") val gyroY: Float,
    @SerializedName("gyroZ") val gyroZ: Float,
    @SerializedName("proximity") val proximity: Float,
    @SerializedName("accMagnitude") val accMagnitude: Float,
    @SerializedName("gyroMagnitude") val gyroMagnitude: Float
)

data class SessionDetailDto(
    @SerializedName("sessionId") val sessionId: String,
    @SerializedName("testId") val testId: String,
    @SerializedName("startTime") val startTime: String,
    @SerializedName("endTime") val endTime: String?,
    @SerializedName("orientation") val orientation: String,
    @SerializedName("deviceModel") val deviceModel: String?,
    @SerializedName("status") val status: String,
    @SerializedName("events") val events: List<ActionEventDetailDto>,
    @SerializedName("sensorSamples") val sensorSamples: List<SensorSampleDetailDto>
)

data class RefreshResponse(val token: String)
data class Distribution(val label: String, val count: Long)
data class RecentSession(val testId: String, val startTime: String, val status: String)
data class Receipt(val sessionId: String, val receivedAt: String, val batchIndex: Int)
data class SampleQuality(val missing: Long, val gaps: Long, val repeated: Long, val invalid: Long, val expected: Long)
data class Dashboard(
    val quality: SampleQuality?, val uploadTrend: List<Distribution>?, val activityCompletions: List<Distribution>?,
    val participants: Long, val sessions: Long, val completed: Long, val events: Long, val samples: Long,
    val incompleteMetadata: Long, val experiments: List<Distribution>, val devices: List<Distribution>,
    val categories: List<Distribution>, val daily: List<Distribution>, val activities: List<Distribution>,
    val recent: List<RecentSession>, val uploads: List<Receipt>, val checkedAt: String
)
data class DatasetPreview(val columns: List<String>, val rows: List<List<String>>, val hasMore: Boolean)
interface AdminApi {
    @GET("api/v1/admin/dashboard")
    suspend fun dashboard(@Header("Authorization") token: String): Response<Dashboard>
    @Streaming @GET("api/v1/admin/datasets/export.csv")
    suspend fun csv(@Header("Authorization") token: String, @QueryMap filters: Map<String, String>): Response<ResponseBody>
    @GET("api/v1/admin/datasets/preview")
    suspend fun preview(@Header("Authorization") token: String, @QueryMap filters: Map<String, String>): Response<DatasetPreview>
    @POST("api/v1/auth/refresh")
    fun refresh(@Body request: Map<String, String>): Call<RefreshResponse>
    @POST("api/v1/auth/logout")
    suspend fun logout(@Body request: Map<String, String>): Response<Void>
    @PUT("api/v1/experiments/{id}")
    suspend fun editExperiment(@Header("Authorization") token: String, @Path("id") id: String, @Body config: Map<String, @JvmSuppressWildcards Any>): Response<Void>
    @POST("api/v1/experiments/{id}/duplicate")
    suspend fun duplicate(@Header("Authorization") token: String, @Path("id") id: String): Response<JsonObject>
    @POST("api/v1/experiments/{id}/assignments")
    suspend fun assign(@Header("Authorization") token: String, @Path("id") id: String, @Body participant: Map<String,String>): Response<JsonObject>
    @POST("api/v1/admin/participants/{id}/withdraw")
    suspend fun withdraw(@Header("Authorization") token: String, @Path("id") id: String): Response<Void>
    @DELETE("api/v1/admin/participants/{id}")
    suspend fun erase(@Header("Authorization") token: String, @Path("id") id: String): Response<Void>
    @GET("api/v1/admin/participants/{id}")
    suspend fun profile(@Header("Authorization") token: String, @Path("id") id: String): Response<JsonObject>

    @POST("api/v1/experiments")
    suspend fun createExperiment(@Header("Authorization") token: String, @Body config: Map<String, @JvmSuppressWildcards Any>): Response<JsonObject>

    @retrofit2.http.PATCH("api/v1/experiments/{id}/status")
    suspend fun changeExperimentStatus(@Header("Authorization") token: String, @Path("id") id: String, @Body status: Map<String, String>): Response<Void>

    @GET("api/v1/experiments")
    suspend fun listExperiments(@Header("Authorization") token: String): Response<List<JsonObject>>

    @GET("health")
    suspend fun checkHealth(): Response<JsonObject>

    @POST("api/v1/auth/admin/login")
    suspend fun adminLogin(@Body request: AdminLoginRequest): Response<AdminLoginResponse>

    @GET("api/v1/sessions")
    suspend fun getSessions(@Header("Authorization") token: String): Response<List<AdminSessionDto>>

    @GET("api/v1/sessions/{sessionId}")
    suspend fun getSessionDetail(
        @Header("Authorization") token: String,
        @Path("sessionId") sessionId: String
    ): Response<SessionDetailDto>

    @GET("api/v1/sessions/admin/export")
    suspend fun exportDataset(@Header("Authorization") token: String): Response<JsonObject>
}

fun validateProductionEndpoint(url: String): String {
    val trimmed = url.trim()
    if (trimmed.isBlank()) {
        throw IllegalStateException("FATAL: Production release build requires an explicitly configured HTTPS backend URL.")
    }
    if (!trimmed.startsWith("https://", ignoreCase = true)) {
        throw IllegalStateException("FATAL: Production URL must use HTTPS. Insecure HTTP is forbidden in release builds.")
    }
    try {
        val uri = java.net.URI(trimmed)
        val host = uri.host?.lowercase() ?: throw IllegalStateException("FATAL: Production URL is malformed: missing valid host.")
        if (host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" ||
            host.startsWith("192.168.") || host.startsWith("10.") ||
            host.matches(Regex("^172\\.(1[6-9]|2[0-9]|3[0-1])\\..*")) ||
            host.endsWith(".local") || host.endsWith(".internal")) {
            throw IllegalStateException("FATAL: Production URL cannot target localhost, emulator, or private LAN address ($host).")
        }
    } catch (e: Exception) {
        if (e is IllegalStateException) throw e
        throw IllegalStateException("FATAL: Production URL is invalid: ${e.message}")
    }
    return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
}

object AdminApiClient {
    private var auth: AdminAuthManager? = null
    private val refreshLock = Any()
    fun attach(manager: AdminAuthManager) { auth = manager }

    @Volatile
    var baseUrl: String = if (BuildConfig.IS_RELEASE) {
        validateProductionEndpoint(BuildConfig.PROD_URL)
    } else if (AdminAuthManager.isEmulator()) {
        BuildConfig.DEFAULT_EMULATOR_URL
    } else {
        BuildConfig.DEFAULT_DEVICE_URL
    }
        set(value) {
            val normalized = if (value.endsWith("/")) value else "$value/"
            if (BuildConfig.IS_RELEASE) {
                validateProductionEndpoint(normalized)
            }
            val parsed = java.net.URI(normalized)
            require(!parsed.host.isNullOrBlank() && parsed.rawUserInfo == null && parsed.rawQuery == null && parsed.rawFragment == null && parsed.path in setOf("", "/")) { "Enter the full server address shown in PowerShell." }
            val replacement = createApi(normalized)
            field = normalized
            _api = replacement
        }

    private var _api: AdminApi = createApi(baseUrl)

    val api: AdminApi
        get() = _api

    fun setServerUrl(url: String) {
        baseUrl = url
    }

    private fun createApi(url: String): AdminApi {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.NONE
        }
        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(false)
            .addInterceptor { chain ->
                val request = chain.request()
                val originalToken = request.header("Authorization")
                val store = auth
                if (originalToken == null || store == null) return@addInterceptor chain.proceed(request)
                if (store.getServerUrl().trimEnd('/') != url.trimEnd('/') || store.getToken() == null)
                    throw java.io.IOException("Sign in to the selected server.")
                val access = store.getToken()
                val sent = request.newBuilder().header("Authorization", "Bearer $access").build()
                val response = chain.proceed(sent)
                if (response.code != 401) return@addInterceptor response
                val updated = synchronized(refreshLock) {
                    if (store.getServerUrl().trimEnd('/') != url.trimEnd('/')) return@synchronized null
                    if (store.getToken() != access) return@synchronized store.getToken()
                    val credential = store.getRefreshToken()
                    if (credential == null) { store.clearToken(); return@synchronized null }
                    val renewed = try {
                        Retrofit.Builder().baseUrl(url)
                            .client(OkHttpClient.Builder().followRedirects(false).build())
                            .addConverterFactory(GsonConverterFactory.create()).build()
                            .create(AdminApi::class.java).refresh(mapOf("refreshToken" to credential)).execute()
                    } catch (_: java.io.IOException) { return@synchronized null }
                    if (renewed.code() in listOf(401, 403)) store.clearToken()
                    renewed.body()?.token?.takeIf { store.getRefreshToken() == credential }?.also { store.updateToken(it) }
                }
                if (updated == null) return@addInterceptor response
                response.close()
                chain.proceed(request.newBuilder().header("Authorization", "Bearer $updated").build())
            }
            .addInterceptor(logging)
            .build()

        return Retrofit.Builder()
            .baseUrl(url)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AdminApi::class.java)
    }
}

