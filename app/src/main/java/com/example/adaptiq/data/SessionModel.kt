package com.example.adaptiq.data

/**
 * Supported research activities in Adapt-IQ
 */
enum class ActivityType(val id: String, val title: String) {
    TYPING("typing", "Typing Activity"),
    GESTURES("gestures", "Gesture Collection"),
    SCROLLING("scrolling", "Scrolling Activity"),
    PORTRAIT_GAMING_RUNNER("portrait_runner", "Portrait Runner Game"),
    PORTRAIT_GAMING_MATCH("portrait_match", "Portrait Match Game"),
    LANDSCAPE_GAMING_DRIVING("landscape_driving", "Landscape Driving Game"),
    MIXED_INTERACTION("mixed_interaction", "Mixed Interaction")
}

/**
 * Status of an activity in the research session
 */
enum class ActivityStatus {
    NOT_STARTED,
    IN_PROGRESS,
    SKIPPED,
    COMPLETED
}

/**
 * Standardized action event recorded during research sessions
 */
data class ActionEvent(
    val eventId: Long,
    val timestamp: Long = System.currentTimeMillis(),
    val elapsedMs: Long,
    val activity: String,
    val orientation: String = "portrait",
    val expectedAction: String,
    val detectedAction: String,
    val result: String, // "successful" or "incorrect"
    val attemptId: Int = 1,
    val durationMs: Long = 0L,
    val touchInfo: String = ""
)

/**
 * Research session metadata
 */
data class SessionMetadata(
    val testId: String = "TEST_001",
    val sessionId: String,
    val startTimeMs: Long = System.currentTimeMillis(),
    val availableSensors: String = "",
    val deviceModel: String = "",
    val isPractice: Boolean = false
)

/** Immutable protocol received from the enrollment transaction, in assigned order. */
data class AssignedActivity(
    val activity: String,
    val durationSeconds: Int,
    val trials: Int,
    val difficulty: String? = null
)

data class AssignedExperiment(
    val id: String,
    val name: String,
    val instructions: String,
    val version: Int,
    val practice: Boolean,
    val activities: List<AssignedActivity>
)

data class EnrolledSession(
    val sessionId: String,
    val participantId: String,
    val age: Int,
    val gender: String,
    val experiment: AssignedExperiment,
    val completed: Set<String> = emptySet(),
    val gameTrials: Map<String, Int> = emptyMap(),
    // Older saved sessions have no skipped field.
    val skipped: Set<String>? = null
) {
    val nextActivity: AssignedActivity?
        get() = experiment.activities.firstOrNull { !isResolved(it.activity) }

    fun progressLabel(): String = "${completed.size} of ${experiment.activities.size} activities complete" +
        if (skipped.isNullOrEmpty()) "" else " · ${skipped.size} skipped"

    fun isResolved(id: String) = id in completed || id in skipped.orEmpty()
}

const val EARLY_PLAY_CODE = "adaptiq-standard-early-play-v1"
const val CHILD_CATALOG_ID = "adaptiq-standard-v1-child"
fun standardCatalogId(age: Int) = when (age) {
    in 1..4 -> EARLY_PLAY_CODE
    in 5..17 -> CHILD_CATALOG_ID
    else -> "adaptiq-standard-v1-adult"
}

val earlyActivityIds = setOf("early_bubbles_v1", "early_roll_v1", "early_shapes_v1")

fun EnrolledSession.canOpen(task: AssignedActivity): Boolean =
    !isResolved(task.activity) && (experiment.id == standardCatalogId(age) ||
        (age in 1..4 && experiment.id == CHILD_CATALOG_ID) || nextActivity?.activity == task.activity)
