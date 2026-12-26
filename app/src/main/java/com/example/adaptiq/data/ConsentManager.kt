package com.example.adaptiq.data

import android.content.Context

/** Previous installations stored one unscoped flag; new enrollments require fresh consent. */
object ConsentManager {
    private const val PREFS = "participant_consent_v2"
    fun isConsentAccepted(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean("accepted", false)
    fun hasGuardianConsent(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean("guardian", false)
    fun setConsentAccepted(context: Context, accepted: Boolean, guardian: Boolean = false) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("accepted", accepted).putBoolean("guardian", accepted && guardian)
            .putLong("timestamp", System.currentTimeMillis()).apply()
        context.getSharedPreferences("adaptiq_recording", Context.MODE_PRIVATE)
            .edit().putBoolean("consent_accepted", accepted).apply()
    }
}
