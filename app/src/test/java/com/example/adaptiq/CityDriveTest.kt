package com.example.adaptiq

import com.example.adaptiq.ui.screens.CityDriveModel
import org.junit.Assert.*
import org.junit.Test

class CityDriveTest {
    private fun drive(fps: Int, seconds: Int): CityDriveModel {
        val model = CityDriveModel("STANDARD") { _,_,_,_,_-> }
        model.pedal(false,true)
        repeat(fps*seconds) { model.advance(1.0/fps) }
        return model
    }

    @Test fun sameCourseAtThirtySixtyAndOneTwentyFrames() {
        val baseline = drive(30,15)
        for (fps in listOf(60,120)) {
            val other = drive(fps,15)
            assertEquals(baseline.distance, other.distance, .015f)
            assertEquals(baseline.score,other.score)
            assertEquals(baseline.missedStops,other.missedStops)
        }
        assertTrue(baseline.missedStops > 0)
    }

    @Test fun holdingBrakeStopsAtLineOnceThenGasMovesAgain() {
        val events = mutableListOf<String>()
        val game = CityDriveModel("STANDARD") { _,detected,_,_,_-> events += detected }
        // Cruise at the initial speed by pulsing throttle. Begin braking at the stopping distance.
        repeat(1800) {
            if (game.signalGap <= 7f + game.speed * game.speed / 1036.8f) {
                if (!game.brake) game.pedal(true,true)
                game.gas = false
            } else game.gas = game.speed < 42f
            game.advance(1.0/60.0)
        }
        assertEquals(0f,game.speed,.01f)
        assertEquals(1,events.count { it=="stopped" })
        assertEquals(0,game.missedStops)
        val start = game.distance
        game.pedal(true,false); game.pedal(false,true)
        repeat(60) { game.advance(1.0/60) }
        assertTrue(game.distance>start)
    }

    @Test fun trafficOutcomeUsesCarPositionAndFiresOnce() {
        fun run(changeLane: Boolean): List<String> {
            val outcomes = mutableListOf<String>()
            val game = CityDriveModel("STANDARD") { action,_,result,_,_-> if(action=="avoid_traffic") outcomes+=result }
            game.gas = true
            repeat(300) {
                if (changeLane && it == 0) { game.beginSteering(); game.steer(-1f) }
                game.advance(1.0/60)
                if (changeLane && game.laneX < -.80f) game.releaseControls().also { game.gas=true }
            }
            return outcomes
        }
        assertEquals("collision",run(false).first())
        assertEquals("successful",run(true).first())
    }
}
