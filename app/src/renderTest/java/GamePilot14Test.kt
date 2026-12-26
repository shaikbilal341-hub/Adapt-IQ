package com.example.adaptiq

import android.content.Context
import android.util.TypedValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.adaptiq.ui.runner3d.Runner3DGLRenderer
import com.example.adaptiq.ui.screens.*
import com.example.adaptiq.ui.theme.AdaptIQTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w740dp-h360dp-land-xhdpi")
class GamePilot14Test {
    @get:Rule val ui = createComposeRule()

    @Test fun darkWindowInDaylight() = verifyBackground()
    @Test @Config(sdk=[35],qualifiers="night") fun darkWindowAtNight() = verifyBackground()
    private fun verifyBackground() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val theme = android.view.ContextThemeWrapper(ctx,R.style.Theme_AdaptIQ)
        val color = TypedValue()
        assertTrue(theme.theme.resolveAttribute(android.R.attr.windowBackground,color,true))
        assertEquals(0xff10131b.toInt(),if (color.resourceId != 0) theme.getColor(color.resourceId) else color.data)
        if(android.os.Build.VERSION.SDK_INT>=31) {
            assertTrue(theme.theme.resolveAttribute(android.R.attr.windowSplashScreenBackground,color,true))
            assertEquals(0xff10131b.toInt(),if(color.resourceId!=0) theme.getColor(color.resourceId) else color.data)
        }
    }

    @Test fun runnerCollectsOnlyOnceAndAllowsTwoQuickLaneChangesAndFastDrop() {
        val coins = mutableListOf<Int>()
        val runner = Runner3DGLRenderer(onCoin={id,_-> coins+=id})
        runner.isRunning=true
        repeat(145) { runner.updateSimulation(1/90f) }
        assertEquals(listOf(0,1,2),coins)
        assertEquals(3,runner.coins)
        assertTrue(runner.swipeLeft())
        assertFalse(runner.swipeLeft())
        assertTrue(runner.swipeRight()); assertTrue(runner.swipeRight())
        assertTrue(runner.jump()); assertFalse(runner.jump())
        repeat(9) {runner.updateSimulation(1/90f)}
        val height = runner.playerY
        assertTrue(runner.slide()); assertFalse(runner.slide())
        runner.updateSimulation(1/90f)
        assertTrue(runner.playerY < height)
        repeat(16) { runner.updateSimulation(1/90f) }
        assertTrue(runner.isSliding)
        assertTrue(runner.jump())
        runner.isPaused = true
        val distance = runner.metersRun
        repeat(90) {runner.updateSimulation(1/90f)}
        assertEquals(distance,runner.metersRun,0f)
        runner.resetTrial()
        assertEquals(0,runner.coins)
    }

    @Test fun liveDrivingControlsAndPause() {
        val events=mutableListOf<String>()
        val details=mutableListOf<Pair<String,String>>()
        ui.mainClock.autoAdvance=false
        ui.setContent { AdaptIQTheme { GamingActivityScreen(initialGameMode=GamingMode.DRIVING,
            practiceEnabled=false,onLogEvent={_,detected,_,_,_,detail,_-> events+=detected; details+=detected to detail},
            onActivityCompleted={},onBack={}) } }
        ui.mainClock.advanceTimeBy(100)
        ui.onNodeWithText("Start").performClick()
        ui.mainClock.advanceTimeBy(150)
        ui.onNodeWithContentDescription("Gas").performTouchInput { click(center) }
        ui.onNodeWithContentDescription("Brake").performTouchInput { click(center) }
        val root = ui.onRoot().fetchSemanticsNode().boundsInRoot.topLeft
        val gas = ui.onNodeWithContentDescription("Gas").fetchSemanticsNode().boundsInRoot.center - root
        val brake = ui.onNodeWithContentDescription("Brake").fetchSemanticsNode().boundsInRoot.center - root
        val wheel = ui.onNodeWithContentDescription("Steering wheel").fetchSemanticsNode().boundsInRoot
        val start = wheel.center - root
        ui.onRoot().performTouchInput {
            down(0, gas)
            down(1, start)
            repeat(6) { index ->
                moveTo(1, start + androidx.compose.ui.geometry.Offset(wheel.width*(index+1)/15f, 0f))
            }
            moveTo(0,brake)
            up(1)
            up(0)
        }
        assertTrue(details.any { it.first=="brake" && "wheel_held=true" in it.second })
        assertTrue(details.any { it.first=="wheel_up" && "path_dp=" in it.second })
        ui.onNodeWithText("Pause").performClick()
        ui.mainClock.advanceTimeBy(80)
        ui.onNodeWithText("Drive paused").assertExists()
        ui.onNodeWithText("Resume").performClick()
        ui.mainClock.advanceTimeBy(80)
        ui.onNodeWithContentDescription("City driving course").assertExists()
        assertTrue(events.containsAll(listOf("start","accelerate","brake","steer_right","pause","resume")))
    }

    @Test fun officialDriveEmitsVersionAndFinishesOnce() = complete(GamingMode.DRIVING, "stops=")
    @Test fun officialRunEmitsVersionAndFinishesOnce() = complete(GamingMode.RUNNER, "coins=")
    private fun complete(mode: GamingMode, resultField: String) {
        val events = mutableListOf<Pair<String, String>>()
        val completed = mutableListOf<String>()
        ui.mainClock.autoAdvance = false
        ui.setContent {
            AdaptIQTheme {
                GamingActivityScreen(initialGameMode = mode, durationSeconds = 2, practiceEnabled = false,
                    onLogEvent = { _, detected, _, _, _, detail, _ -> events += detected to detail },
                    onActivityCompleted = { completed += it }, onBack = {})
            }
        }
        ui.mainClock.advanceTimeBy(100)
        ui.onNodeWithText("Start").performClick()
        ui.mainClock.advanceTimeBy(140)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(3))
        ui.mainClock.advanceTimeBy(350)
        ui.runOnIdle {
            assertTrue(events.single { it.first == "start" }.second.contains("game_version=$MOTION_GAME_VERSION"))
            assertTrue(events.single { it.first == "completed_trial" }.second.contains(resultField))
            assertEquals(listOf(mode.name.lowercase()), completed)
        }
    }
}
