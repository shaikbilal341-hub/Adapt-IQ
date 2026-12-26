package com.example.adaptiq

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.adaptiq.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi")
class StandardCatalogTest {
    @get:Rule val ui = createEmptyComposeRule()
    private fun context(): Context {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        if (runCatching { androidx.work.WorkManager.getInstance(ctx) }.isFailure)
            androidx.work.WorkManager.initialize(ctx, androidx.work.Configuration.Builder().build())
        return ctx
    }

    @Test fun ageChangesConsentAndFormSurvivesReadingPrivacy() {
        val ctx = context()
        ctx.getSharedPreferences("participant_workspace_v2", Context.MODE_PRIVATE).edit().clear().commit()
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onNodeWithText("Your details").assertExists()
            ui.onNodeWithText("Experiment joining code").assertDoesNotExist()
            val submit = ui.onNodeWithText("Show activities")
            submit.assertIsNotEnabled()
            val age = ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))
            age.performScrollTo().performTextInput("22")
            ui.onNodeWithText("Prefer not to say").performScrollTo().performClick()
            ui.onNodeWithText("I consent to take part.").performScrollTo().performClick()
            submit.assertIsEnabled()
            ui.onNodeWithText("Read study and privacy details").performScrollTo().performClick()
            ui.onNodeWithText("Back", substring = false).performScrollTo().performClick()
            submit.assertIsEnabled()
            age.performScrollTo().performTextReplacement("16")
            submit.assertIsNotEnabled()
            ui.onNodeWithText("I agree to take part.").performScrollTo().performClick()
            submit.assertIsNotEnabled()
            ui.onNodeWithText("As parent or guardian, I give permission.").performScrollTo().performClick()
            submit.assertIsEnabled()
        }
    }

    @Test fun standardSessionOpensSecondTaskWithoutRecordingUntilStartAndRetainsDone() {
        val ctx = context()
        val prefs = ctx.getSharedPreferences("participant_workspace_v2", Context.MODE_PRIVATE)
        val tasks = listOf(AssignedActivity("holding_phone",15,1), AssignedActivity("tap_precision",30,1))
        val protocol = AssignedExperiment(standardCatalogId(22), "Standard", "Choose an activity.", 1, false, tasks)
        val session = EnrolledSession("session_standard","person",22,"Male",protocol)
        ConsentManager.setConsentAccepted(ctx,true)
        prefs.edit().putString("session", Gson().toJson(session)).putBoolean("recording",false).commit()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ui.onNodeWithText("Tap precision").performScrollTo().performClick()
            ui.onNodeWithText("Start", substring = false).assertExists()
            assertFalse(prefs.getBoolean("recording",false))
            ui.onNodeWithText("Start", substring = false).performScrollTo().performClick()
            ui.onNodeWithContentDescription("Tap target").performScrollTo().performClick()
            ui.onNodeWithText("Done · Tap precision").assertExists()
            assertEquals(setOf("tap_precision"), Gson().fromJson(prefs.getString("session",""), EnrolledSession::class.java).completed)
            scenario.recreate()
            ui.onNodeWithText("✓ Done").assertExists()
            ui.onNodeWithText("Hold the phone").performScrollTo().performClick()
            ui.onNodeWithText("Start", substring = false).assertExists()
        }
    }

    @Test fun earlyPlayKeepsSkipsOnReopenAndReachesTheSummary() {
        val ctx = context()
        val prefs = ctx.getSharedPreferences("participant_workspace_v2", Context.MODE_PRIVATE)
        val tasks = listOf(AssignedActivity("early_bubbles_v1",90,2), AssignedActivity("early_roll_v1",90,2))
        val study = AssignedExperiment(CHILD_CATALOG_ID, "Early play", "", 1, false, tasks)
        val session = EnrolledSession("session_early", "person", 3, "", study)
        ConsentManager.setConsentAccepted(ctx, true, true)
        prefs.edit().putString("session", Gson().toJson(session)).putBoolean("recording", false).commit()
        fun tap(label: String) = ui.onNodeWithText(label, substring = false).performScrollTo().performClick()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            tap("Pop the bubble")
            tap("Start")
            repeat(2) { ui.onNodeWithContentDescription("Bubble").performScrollTo().performTouchInput { click(center) } }
            tap("Next activity · Roll the ball")
            tap("Start")
            tap("Grown-up: skip")
            ui.onNodeWithText("Skip activity").performClick()
            tap("View session summary")
            ui.onNodeWithText("1 of 2 activities complete · 1 skipped").assertExists()
            val saved = Gson().fromJson(prefs.getString("session", ""), EnrolledSession::class.java)
            assertEquals(setOf("early_bubbles_v1"), saved.completed)
            assertEquals(setOf("early_roll_v1"), saved.skipped)
            assertNull(saved.nextActivity)
            assertFalse(prefs.getBoolean("recording", true))
            scenario.recreate()
            assertNull(Gson().fromJson(prefs.getString("session", ""), EnrolledSession::class.java).nextActivity)
        }
    }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun mixedActivityPaintsItsOwnDarkBackgroundInDayMode() {
        val ctx = context()
        val prefs = ctx.getSharedPreferences("participant_workspace_v2", Context.MODE_PRIVATE)
        val study = AssignedExperiment(standardCatalogId(22), "Standard", "", 1, false,
            listOf(AssignedActivity("mixed_interaction", 30, 1)))
        val session = EnrolledSession("session_colour", "person", 22, "Male", study)
        ConsentManager.setConsentAccepted(ctx, true)
        prefs.edit().putString("session", Gson().toJson(session)).putBoolean("recording", false).commit()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            ui.onNodeWithText("Mixed interaction").performScrollTo().performClick()
            ui.onNodeWithText("Start").performScrollTo().performClick()
            ui.onNodeWithText("Mixed Interaction").assertExists()
            ui.waitForIdle()
            scenario.onActivity { activity ->
                val view = activity.window.decorView
                val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bitmap))
                for (row in 1..3) assertEquals(0xff10131b.toInt(), bitmap.getPixel(2, bitmap.height * row / 4))
                bitmap.recycle()
            }
        }
    }
}
