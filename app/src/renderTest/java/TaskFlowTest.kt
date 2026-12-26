package com.example.adaptiq

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.adaptiq.ui.components.*
import com.example.adaptiq.ui.screens.*
import com.example.adaptiq.ui.theme.AdaptIQTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi")
class TaskFlowTest {
    @get:Rule val ui = createComposeRule()
    private val actions = mutableListOf<String>()
    private var finished = 0
    private val record: (String, String, String, Int, Long, String) -> Unit =
        { expected, _, result, _, _, _ -> actions += "$expected/$result" }

    private fun show(trials: Int, task: @Composable () -> Unit) {
        ui.setContent {
            AdaptIQTheme {
                CompositionLocalProvider(LocalResearchProtocol provides ActivityProtocol(practiceEnabled = false, trials = trials)) {
                    task()
                }
            }
        }
    }

    @Test fun consecutiveTargetsMoveAndFinalHitSaves() {
        show(6) { TapPrecisionActivityScreen(record, { finished++ }, {}) }
        val target = ui.onNodeWithContentDescription("Tap target")
        var last: Offset? = null
        repeat(6) {
            target.performScrollTo()
            val center = target.fetchSemanticsNode().positionInRoot
            assertNotEquals(last, center)
            last = center
            target.performClick()
        }
        ui.runOnIdle {
            assertEquals(6, actions.size)
            assertEquals(1, finished)
        }
    }

    @Test fun realTouchMissStaysOnTargetAndHitMeasuresDistance() {
        val details = mutableListOf<String>()
        show(1) { TapPrecisionActivityScreen({ _, detected, _, _, _, detail -> details += "$detected/$detail" }, { finished++ }, {}) }
        val area = ui.onNodeWithContentDescription("Tap area").performScrollTo()
        area.performTouchInput { click(Offset(1f,1f)) }
        ui.waitForIdle()
        assertEquals(0,finished)
        val center = ui.onNodeWithContentDescription("Tap target").fetchSemanticsNode().boundsInRoot.center
        val bounds = area.fetchSemanticsNode().boundsInRoot
        area.performTouchInput { click(center - bounds.topLeft) }
        ui.runOnIdle {
            assertEquals(1,finished)
            assertEquals(2,details.size)
            assertTrue(details[0].startsWith("miss/"))
            assertTrue(details[1].startsWith("tap/"))
            assertTrue(details.all { "input=touch" in it && "error_radii=" in it })
        }
    }

    @Test fun releaseAtTargetAdvancesSlider() {
        show(2) { SliderControlActivityScreen(record, { finished++ }, {}) }
        val slider = ui.onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.SetProgress)).performScrollTo()
        slider.performTouchInput { click(center) }
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(350)
        ui.onNodeWithText("Target: 80").assertExists()
        assertEquals(listOf("slider_target=50/successful"), actions)
    }

    @Test fun twoFingerSpreadRegistersOnce() {
        show(1) { MultiTouchActivityScreen(record, { finished++ }, {}) }
        ui.onNodeWithContentDescription("Two-finger gesture area").performScrollTo().performTouchInput {
            down(0, center - Offset(35f, 0f))
            down(1, center + Offset(35f, 0f))
            moveTo(1, center + Offset(90f, 0f))
            up(1)
            up(0)
        }
        ui.runOnIdle {
            assertEquals(listOf("multi_touch/successful"), actions)
            assertEquals(1, finished)
        }
    }

    @Test fun navigationRequiresReachingGoal() {
        show(1) { NavigationTaskActivityScreen(record, { finished++ }, {}) }
        ui.onNodeWithText("Account").performScrollTo().performClick()
        ui.onNodeWithText("Settings", substring = false).performScrollTo().performClick()
        ui.mainClock.advanceTimeBy(1100)
        ui.runOnIdle {
            assertEquals(listOf("navigate_to_Settings/step", "navigate_to_Settings/successful"), actions)
            assertEquals(1, finished)
        }
    }

    @Test fun dragCanRetryAndReachOppositeCorner() {
        show(1) { DragAndDropActivityScreen(record, { finished++ }, {}) }
        val tile = ui.onNodeWithText("Drag Me").performScrollTo()
        val drop = ui.onNodeWithText("Drop").performScrollTo()
        val delta = drop.fetchSemanticsNode().boundsInRoot.center - tile.fetchSemanticsNode().boundsInRoot.center
        tile.performTouchInput { swipe(center, center + delta, 350L) }
        ui.runOnIdle {
            assertEquals(listOf("drag/successful"), actions)
            assertEquals(1, finished)
        }
    }

    @Test fun scrollPreviewReceivesBothDirections() {
        show(1) { ScrollingActivityScreen(record, { finished++ }, {}) }
        val area = ui.onNodeWithContentDescription("Scrolling area").performScrollTo()
        area.performTouchInput { swipeUp() }
        ui.mainClock.advanceTimeBy(550)
        area.performTouchInput { swipeDown() }
        ui.mainClock.advanceTimeBy(550)
        ui.runOnIdle {
            assertEquals(listOf("scroll_down/successful", "scroll_up/successful"), actions)
        }
    }

    @Test fun visualSearchAllowsRetry() {
        show(1) { VisualSearchActivityScreen(record, { finished++ }, {}) }
        ui.onNodeWithText("A").performScrollTo().performClick()
        ui.onNodeWithText("X").performScrollTo().performClick()
        ui.mainClock.advanceTimeBy(1000)
        ui.runOnIdle {
            assertEquals(listOf("find_X/incorrect", "find_X/successful"), actions)
            assertEquals(1, finished)
        }
    }
}
