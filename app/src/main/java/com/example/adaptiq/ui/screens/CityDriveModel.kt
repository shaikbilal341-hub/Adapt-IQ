package com.example.adaptiq.ui.screens

import kotlin.math.*
import kotlin.random.Random

internal class CityTraffic(val id: Int, val lane: Int, var metres: Float, val style: Int,
                          val speed: Float, val onset: Long) {
    var evaluated = false
    var reaction = -1L
}

internal class CityDriveModel(difficulty: String, private val event: (String, String, String, Long, String) -> Unit) {
    private val random = Random(7319)
    private val spacing = when (difficulty) { "EASY" -> 54f; "HARD" -> 32f; else -> 42f }
    private var nextSpawn = 0f
    private var sequence = 0
    private var hold = 0f
    private var latencyTotal = 0L
    private var reactions = 0
    private var bonus = 0
    private var elapsed = 0.0
    private var remainder = 0.0
    private var steeringAnchor = 0f
    private var heldFrom = 0L
    private var gasFrom = 0L
    private var brakeFrom = 0L
    private var ticks = 0L
    var desiredLane = 0f; private set
    private var steeringAction = 0
    private var signalCueMs = -1L
    private var firstBrakeMs = -1L
    private var shoulder = false
    private var feedbackUntil = 0.0

    val traffic = mutableListOf<CityTraffic>()
    var distance = 0f; private set
    var laneX = 0f; private set // Lane centers are -1, 0 and 1.
    var speed = 42f; private set
    var wheel = 0f; private set
    var wheelInput = 0f; private set
    var wheelHeld = false; private set
    var gas = false
    var brake = false
    var signalAt = 82f; private set
    var cleared = false; private set
    var goodStops = 0; private set
    var missedStops = 0; private set
    var avoided = 0; private set
    var collisions = 0; private set
    var inputs = 0; private set
    var feedback = ""; private set
    val score get() = (distance.toInt() / 4 + bonus).coerceAtLeast(0)
    val averageReaction get() = if (reactions == 0) -1L else latencyTotal / reactions
    val signalGap get() = signalAt - distance
    val shouldBrake get() = !cleared && signalGap <= 5f + speed / 3.6f * .65f + speed*speed/288f
    val signalWarned get() = !cleared && (signalGap <= 65f || shouldBrake)
    val nearestTrafficGap get() = traffic.asSequence()
        .filter { !it.evaluated && it.metres >= distance && abs(it.lane-laneX) < .52f }
        .minOfOrNull { it.metres-distance } ?: Float.POSITIVE_INFINITY
    private val ms get() = (elapsed * 1000).toLong()

    fun beginSteering() {
        if (wheelHeld) return
        steeringAnchor = laneX
        desiredLane = laneX
        wheelInput = 0f
        wheelHeld = true
        heldFrom = ms
        event("steer", "wheel_down", "input", -1, sample())
    }

    fun endSteering(gesture: String = "", touchDuration: Long? = null) {
        if (!wheelHeld) return
        wheelHeld = false
        event("steer", "wheel_up", "input", touchDuration ?: (ms - heldFrom), sample() + gesture)
        wheelInput = 0f
        steeringAction = 0
    }

    fun releaseControls() {
        endSteering()
        pedal(true, false)
        pedal(false, false)
        desiredLane = laneX
    }

    private fun sample() = "control=analog_drag,active_ms=$ms,thumb=$wheelInput,wheel=$wheel," +
        "lane_x=$laneX,target_x=$desiredLane,speed_kmh=$speed,wheel_held=$wheelHeld,gas=$gas,brake=$brake"

    fun pedal(braking: Boolean, pressed: Boolean) {
        if ((if (braking) brake else gas) == pressed) return
        if (braking) brake = pressed else gas = pressed
        val action = if (braking) "brake" else "accelerate"
        if (pressed) {
            inputs++
            if (braking) {
                brakeFrom = ms
                if (!cleared && signalCueMs >= 0 && firstBrakeMs < 0) firstBrakeMs = ms
            } else gasFrom = ms
            event(action, action, "successful", -1, sample())
        } else {
            event(action, action + "_up", "input", ms - (if (braking) brakeFrom else gasFrom), sample())
        }
    }

    fun steer(input: Float) {
        if (!wheelHeld) return
        wheelInput = input.coerceIn(-1f, 1f)
        // Fine adjustments near the thumb's starting point, full lane changes on longer strokes.
        val sensitivity = .70f + .30f * abs(wheelInput)
        desiredLane = (steeringAnchor + 2.25f * wheelInput * sensitivity).coerceIn(-1.34f,1.34f)
        val direction = when { wheelInput > .17f -> 1; wheelInput < -.17f -> -1; else -> 0 }
        if (direction != 0 && direction != steeringAction) {
            inputs++
            val car = traffic.filter { !it.evaluated && it.metres >= distance && abs(it.lane - laneX) < .65f }
                .minByOrNull { it.metres }
            if (car != null && car.reaction < 0) car.reaction = ms - car.onset
            val action = if (direction < 0) "steer_left" else "steer_right"
            event("steer", action, "successful", -1, "lane_x=$laneX,wheel=$wheelInput")
        }
        steeringAction = direction
    }

    fun advance(seconds: Double) {
        remainder += seconds.coerceIn(0.0, .25)
        val tick = 1.0 / 120.0
        while (remainder + 1e-10 >= tick) {
            step(tick.toFloat())
            remainder -= tick
        }
    }

    private fun message(text: String) { feedback = text; feedbackUntil = elapsed + 1.3 }

    private fun step(dt: Float) {
        elapsed += dt
        if (feedback.isNotEmpty() && elapsed >= feedbackUntil) feedback = ""
        val power = when {
            brake -> -40f
            gas -> 22f - speed * .075f
            else -> -2f - speed * .025f
        }
        speed = (speed + power * dt).coerceIn(0f, 115f)
        wheel += ((if (wheelHeld) wheelInput else 0f) - wheel) * (1f - exp(-11f * dt))
        val error = desiredLane - laneX
        val speedFactor = (speed / 20f).coerceIn(0f, 1f)
        val laneChange = error * (1f - exp(-7.5f * speedFactor * dt))
        laneX += laneChange.coerceIn(-2.65f * dt * speedFactor, 2.65f * dt * speedFactor)
        if (++ticks % 12L == 0L) event("drive_control", "control_sample", "observed", -1, sample())
        if (abs(laneX) > 1.22f && !shoulder) {
            shoulder = true
            event("stay_in_lane","lane_deviation","deviation",-1,"lane_x=$laneX")
        } else if (abs(laneX) < 1.15f) shoulder = false
        distance += speed * dt / 3.6f
        if (distance >= nextSpawn) {
            val lane = if (sequence == 0) 0 else random.nextInt(-1,2)
            val sightDistance = (speed/3.6f * 3.3f + 20f).coerceIn(58f, 126f)
            traffic += CityTraffic(++sequence, lane, distance + sightDistance, random.nextInt(4),
                2f + random.nextFloat() * 2.2f, ms)
            nextSpawn += spacing
        }
        val cars = traffic.iterator()
        while (cars.hasNext()) {
            val car = cars.next()
            car.metres += car.speed * dt
            val gap = car.metres - distance
            if (!car.evaluated) {
                val hit = abs(gap) <= 3.0f && abs(laneX - car.lane) < .48f
                if (hit || gap < -3f) {
                    car.evaluated = true
                    if (hit) {
                        collisions++; bonus -= 25
                        speed *= .68f
                        message("Contact · ease off")
                    } else {
                        avoided++; bonus += 35
                        message("Clean pass")
                        if (car.reaction >= 0) { reactions++; latencyTotal += car.reaction }
                    }
                    event("avoid_traffic", if (hit) "contact" else "clear_pass", if (hit) "collision" else "successful",
                        car.reaction, "encounter=${car.id},trafficLane=${car.lane+1},player_x=$laneX,speed_kmh=${speed.toInt()}")
                }
            }
            if (gap < -14f || gap > 135f) cars.remove()
        }
        if (!cleared) {
            if (signalCueMs < 0 && signalWarned) {
                signalCueMs = ms
                event("stop_at_signal", "signal_cue", "observed", -1, "line_m=$signalAt,active_ms=$ms")
            }
            hold = if (signalGap in 0f..12f && speed < 1f) hold + dt else 0f
            if (hold >= .5f || signalGap < 0f) {
                val stopped = hold >= .5f
                if (stopped) { goodStops++; bonus += 50 } else { missedStops++; bonus -= 15 }
                event("stop_at_signal", if (stopped) "stopped" else "crossed_red",
                    if (stopped) "successful" else "incorrect", if (firstBrakeMs < 0) -1 else firstBrakeMs-signalCueMs, "line_m=$signalAt,gap_m=$signalGap,speed_kmh=${speed.toInt()}")
                message(if (stopped) "Green · press gas" else "Missed stop")
                cleared = true
            }
        } else if (signalGap < -14f) {
            signalCueMs = -1
            firstBrakeMs = -1
            signalAt += 138f
            cleared = false
            hold = 0f
        }
    }
}
