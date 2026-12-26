package com.example.adaptiq

import com.example.adaptiq.ui.runner3d.Runner3DGLRenderer
import com.example.adaptiq.ui.screens.CityDriveModel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GamePilot15Test {
    @Test fun hazardWarningsPrecedeContactInEveryLaneAtEachDifficultyAndFrameRate() {
        for (difficulty in listOf("EASY", "STANDARD", "HARD")) {
            for (fps in listOf(30, 60, 120)) {
                var now = 0f
                val warnings = mutableMapOf<Int, Float>()
                val contacts = mutableListOf<Int>()
                val allLanes = mutableSetOf<Int>()
                val game = Runner3DGLRenderer(difficulty = difficulty,
                    onWarning = { obs, _ ->
                        assertNull(warnings.put(obs.obstacleId, now))
                        allLanes += obs.lane
                    },
                    onEventCollision = { contacts += it.obstacleId },
                    onEventAvoided = { obs, _ -> contacts += obs.obstacleId })
                game.isRunning = true
                repeat(70*fps) {
                    now += 1f/fps
                    val before = contacts.size
                    game.updateSimulation(1f/fps)
                    if (contacts.size > before) {
                        val lead = now - warnings.getValue(contacts.last())
                        assertEquals(game.warningSeconds, lead, 2f/fps)
                    }
                    val cue = game.upcoming
                    if (cue != null && cue.lane != game.targetLane) assertTrue(cue.secondsLeft > 0)
                }
                assertTrue(contacts.size >= 9)
                assertEquals(setOf(0,1,2), allLanes)
                assertEquals(contacts.distinct(), contacts)
                assertEquals(contacts.size, game.obstaclesEncountered)
            }
        }
    }

    @Test fun laneChangeWhileWarningActiveKeepsTheSameHazardVisible() {
        val game = Runner3DGLRenderer()
        game.isRunning = true
        repeat(360) { game.updateSimulation(1f/90) }
        val warning = requireNotNull(game.upcoming)
        game.swipeRight()
        game.updateSimulation(1f/90)
        assertEquals(warning.lane, game.upcoming?.lane)
        val before = game.upcoming
        game.isPaused = true
        repeat(500) { game.updateSimulation(1f/60) }
        assertEquals(before,game.upcoming)
        game.resetTrial()
        assertNull(game.upcoming)
    }

    @Test fun steeringHoldsPositionWhenReleasedAndProducesComparableSamples() {
        val events = mutableListOf<Pair<String,String>>()
        val model = CityDriveModel("STANDARD") { _, kind, _, _, data -> events += kind to data }
        model.beginSteering()
        model.steer(.34f)
        model.pedal(false,true)
        repeat(60) { model.advance(1.0/60) }
        val target = model.desiredLane
        assertTrue(target in .4f..1f)
        model.endSteering(",path_dp=40.0",200)
        repeat(60) { model.advance(1.0/60) }
        assertEquals(target, model.laneX, .004f)
        val samples = events.filter { it.first == "control_sample" }
        assertEquals(20, samples.size)
        assertTrue(samples.first().second.contains("gas=true"))
        assertTrue(samples.first().second.contains("wheel_held=true"))
        assertTrue(samples.last().second.contains("wheel_held=false"))
        assertTrue(events.single { it.first=="wheel_up" }.second.contains("path_dp=40.0"))
    }
}
