package com.example.adaptiq

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.adaptiq.data.*
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class AssignedSequenceTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun finishingSavesBeforeNextAndRoutesToAssignedTask() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        if (runCatching { androidx.work.WorkManager.getInstance(ctx) }.isFailure) {
            androidx.work.WorkManager.initialize(ctx, androidx.work.Configuration.Builder().build())
        }
        val prefs = ctx.getSharedPreferences("participant_workspace_v2", Context.MODE_PRIVATE)
        val activities = listOf(AssignedActivity("tap_precision", 60, 1), AssignedActivity("visual_search", 60, 1))
        val study = AssignedExperiment("study_test", "Touch test", "", 1, false, activities)
        val session = EnrolledSession("session_test", "tester", 22, "", study)
        ConsentManager.setConsentAccepted(ctx, true)
        prefs.edit().putString("session", Gson().toJson(session)).commit()
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onNodeWithText("Tap precision", substring = true).performScrollTo().performClick()
            ui.onNodeWithText("Start", substring = false).performScrollTo().performClick()
            ui.onNodeWithContentDescription("Tap target").performScrollTo().performClick()
            ui.onNodeWithText("Done · Tap precision").assertExists()
            val saved = Gson().fromJson(prefs.getString("session", ""), EnrolledSession::class.java)
            assertEquals(setOf("tap_precision"), saved.completed)
            ui.onNodeWithText("Next activity · Visual search").performClick()
            ui.onNodeWithText("Start", substring = false).performScrollTo().performClick()
            ui.onNodeWithText("X", substring = false).performScrollTo().performClick()
            ui.onNodeWithText("View session summary").assertExists()
            val finalSession = Gson().fromJson(prefs.getString("session", ""), EnrolledSession::class.java)
            assertEquals(setOf("tap_precision", "visual_search"), finalSession.completed)
        }
    }
}
