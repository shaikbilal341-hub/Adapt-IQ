package com.example.adaptiq.sync

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SessionCredentials(context: Context) {
    private val preferences = EncryptedSharedPreferences.create(
        context, "adaptiq_upload_credentials",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun save(sessionId: String, token: String, refreshToken: String, baseUrl: String = AdaptIqHttpClient.baseUrl) {
        check(preferences.edit().putString("$sessionId.access", token)
            .putString("$sessionId.refresh", refreshToken).putString("$sessionId.server", baseUrl).commit())
    }

    fun access(sessionId: String) = preferences.getString("$sessionId.access", null)
    fun refresh(sessionId: String) = preferences.getString("$sessionId.refresh", null)
    fun server(sessionId: String) = preferences.getString("$sessionId.server", null)

    suspend fun resolvedServer(sessionId: String): String? {
        val saved = server(sessionId) ?: return null
        return verifiedStudyOrigin(saved, getDefaultBaseUrl()) { verifyReplacement(sessionId, it) }
    }

    suspend fun verifyReplacement(sessionId: String, url: String): Boolean {
        val refresh = refresh(sessionId) ?: return false
        val challenge = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        val response = AdaptIqHttpClient.createApi(url).serverProof(mapOf("sessionId" to sessionId, "challenge" to challenge))
        val proof = response.body()?.get("proof") ?: return false
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(refresh.toByteArray())
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(digest, "HmacSHA256"))
        val host = java.net.URI(url).rawAuthority.lowercase()
        val expected = mac.doFinal("adaptiq-v1|$host|$sessionId|$challenge".toByteArray())
        if (!java.security.MessageDigest.isEqual(expected, android.util.Base64.decode(proof, android.util.Base64.DEFAULT))) return false
        return preferences.edit().putString("$sessionId.server", url).commit()
    }

    fun isCurrent(sessionId: String) = preferences.getString("current", null) == sessionId

    fun setCurrent(sessionId: String?) {
        preferences.edit().putString("current",sessionId).apply()
    }

    fun clear(sessionId: String) {
        preferences.edit().remove("$sessionId.access").remove("$sessionId.refresh").remove("$sessionId.server").apply()
    }
}
