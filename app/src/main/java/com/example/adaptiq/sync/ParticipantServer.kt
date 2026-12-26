package com.example.adaptiq.sync

import java.io.IOException

internal const val PILOT_STUDY_SERVER = "https://tricky-riveter-spinout.ngrok-free.dev/"
private val retiredStudyOrigins = setOf(
    "https://vegetables-lows-hostels-rewards.trycloudflare.com",
    "https://notification-relationships-rpm-roman.trycloudflare.com"
)

internal fun replacesStudyOrigin(saved: String?, configured: String): Boolean =
    configured == PILOT_STUDY_SERVER && saved?.trimEnd('/')?.lowercase() in retiredStudyOrigins

internal fun participantServer(saved: String?, configured: String): String =
    if (saved.isNullOrBlank() || saved.trimEnd('/') == "https://research.example.invalid" ||
        replacesStudyOrigin(saved, configured)) configured else saved

// A queued recording keeps its original server binding until the original study database proves ownership.
internal suspend fun verifiedStudyOrigin(
    saved: String, configured: String, verify: suspend (String) -> Boolean
): String {
    if (!replacesStudyOrigin(saved, configured)) return saved
    if (!verify(configured)) throw IOException("The study server could not verify the saved session yet.")
    return configured
}
