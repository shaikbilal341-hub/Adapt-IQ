package com.example.adaptiq

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.adaptiq.data.*
import com.example.adaptiq.ui.components.ActivityProtocol
import com.example.adaptiq.ui.components.LocalResearchProtocol
import com.example.adaptiq.ui.screens.EarlyPlayScreen
import com.example.adaptiq.ui.theme.AdaptIQTheme
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi")
class EarlyPlayTest {
    @get:Rule val ui = createComposeRule()
    private val events = mutableListOf<Pair<String,String>>()
    private val rounds = mutableListOf<Int>()
    private var finished = 0
    private var skipped = 0
    private var starts = 0
    private fun show(task: String, count: Int = 2) {
        ui.setContent {
            AdaptIQTheme {
                CompositionLocalProvider(LocalResearchProtocol provides ActivityProtocol(
                    practiceEnabled = false, trials = count, onOfficialStart = { starts++ }, onTrialChanged = { rounds += it }
                )) {
                    EarlyPlayScreen(task, { _,detected,result,_,_,_ -> events += detected to result },
                        { finished++ }, { skipped++ }, {})
                }
            }
        }
    }

    @Test fun twoBubbleTapsCompleteOneToddlerActivity() {
        show("early_bubbles_v1")
        repeat(2) { ui.onNodeWithContentDescription("Bubble").performScrollTo().performTouchInput { click(center) } }
        assertEquals(1, starts)
        assertEquals(listOf(2), rounds)
        assertEquals(listOf("tap_bubble" to "successful", "tap_bubble" to "successful"), events)
        assertEquals(1, finished)
    }

    @Test fun shapeMistakeKeepsThePromptAndSkipIsSeparateFromSuccess() {
        show("early_shapes_v1")
        ui.onNodeWithContentDescription("Triangle").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Match this circle").assertExists()
        ui.onNodeWithContentDescription("Circle").performClick()
        ui.onNodeWithContentDescription("Match this triangle").assertExists()
        ui.onNodeWithText("Grown-up: skip").performScrollTo().performClick()
        ui.onNodeWithText("Keep playing").performClick()
        ui.onNodeWithText("Grown-up: skip").performClick()
        ui.onNodeWithText("Skip activity", substring = false).performClick()
        assertEquals(listOf("select_shape" to "incorrect", "select_shape" to "successful"), events)
        assertEquals(1, skipped)
        assertEquals(0, finished)
    }

    @Test fun draggingTheBallAcrossTheBoardAdvancesTheRound() {
        show("early_roll_v1")
        repeat(2) {
            ui.onNodeWithContentDescription("Ball and hoop").performScrollTo().performTouchInput {
                swipe(androidx.compose.ui.geometry.Offset(width*.14f,centerY),
                    androidx.compose.ui.geometry.Offset(width*.90f,centerY),durationMillis=450)
            }
        }
        assertEquals(1, finished)
        assertEquals(2, events.count { it == ("roll_ball" to "successful") })
    }

    @Test fun boundaryAndSavedSessionRulesAreConsistent() {
        for (age in 1..4) assertEquals(EARLY_PLAY_CODE, standardCatalogId(age))
        for (age in listOf(5,12,17)) assertEquals(CHILD_CATALOG_ID, standardCatalogId(age))
        assertEquals("adaptiq-standard-v1-adult", standardCatalogId(18))
        val activities = listOf(AssignedActivity("early_bubbles_v1",90,2), AssignedActivity("early_roll_v1",90,2))
        val study = AssignedExperiment(CHILD_CATALOG_ID,"Early play","",1,false,activities)
        val original = EnrolledSession("session","participant",4,"",study)
        val saved = original.copy(completed=setOf(activities[1].activity), skipped=setOf(activities[0].activity))
        val restored = Gson().fromJson(Gson().toJson(saved), EnrolledSession::class.java)
        assertNull(restored.nextActivity)
        assertFalse(restored.canOpen(activities[0]))
        assertTrue(restored.progressLabel().endsWith("1 skipped"))
        val legacy = Gson().fromJson(Gson().toJson(original), EnrolledSession::class.java)
        assertEquals(activities.first(), legacy.nextActivity)
        assertTrue(legacy.canOpen(activities[1]))
    }
}
