package com.example.adaptiq.ui.runner3d

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import com.example.adaptiq.ui.screens.RunnerActionState
import com.example.adaptiq.ui.screens.RunnerObstacle
import com.example.adaptiq.ui.screens.RunnerObstacleType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import java.util.Random
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High-Performance Native OpenGL ES 2.0 Renderer for Adapt-IQ Temple Explorer 3D.
 * Delivers a true Temple Run-inspired 3D endless runner:
 * - Fully articulated 3D human adventurer model with proper anatomy, leather jacket,
 *   fedora hat, expedition backpack, articulated limbs, and realistic running/jumping/sliding animations.
 * - Ancient Mayan/Aztec temple ruins environment with textured stone highway, carved monolith pillars,
 *   flickering fire braziers, distant stepped pyramids, and rainforest banyan trees.
 * - Distinguishable 3D obstacles: Fallen mossy logs (jump), ruined stone arches (slide),
 *   and giant Aztec idol totems (dodge).
 * Obstacles travel with the road and announce their lane before contact.
 */
data class RunnerWarning(val lane: Int, val type: RunnerObstacleType, val secondsLeft: Int)

class Runner3DGLRenderer(
    var isPractice: Boolean = false,
    val difficulty: String = "STANDARD",
    val onEventCollision: (obstacle: RunnerObstacle) -> Unit = {},
    val onEventAvoided: (obstacle: RunnerObstacle, latencyMs: Long) -> Unit = { _, _ -> },
    val onCoin: (id: Int, lane: Int) -> Unit = { _, _ -> },
    private val resources: android.content.res.Resources? = null,
    private val onWarning: (RunnerObstacle, Float) -> Unit = { _, _ -> }
) : GLSurfaceView.Renderer {

    // Gameplay & Kinematics State
    @Volatile var isRunning = false
    @Volatile var isPaused = false
        @Synchronized set(value) {
            if (field != value) lastFrameTimeNanos = 0L
            field = value
        }

    @Volatile var targetLane = 1 // 0: Left, 1: Center, 2: Right
        private set
    var currentLaneX = 0.0f
        private set

    var playerY = 0.0f
        private set
    var isJumping = false
        private set
    var jumpProgress = 0.0f
        private set
    var isSliding = false
        private set
    var slideProgress = 0.0f
        private set

    var playerActionState = RunnerActionState.RUNNING
        private set

    val runningSpeed = when (difficulty) { "EASY" -> 9f; "HARD" -> 11f; else -> 10f }
    val spawnDistance = 72f
    val warningSeconds = when (difficulty) { "EASY" -> 4.8f; "HARD" -> 3.6f; else -> 4.2f }
    // Geometry and collision timing both advance at the track's world speed.
    private val approachTime = spawnDistance / runningSpeed

    @Volatile var metersRun = 0.0f
        private set
    @Volatile var score = 0
        private set
    @Volatile var obstaclesEncountered = 0
        private set
    @Volatile var obstaclesAvoided = 0
        private set
    @Volatile var obstaclesCollided = 0
        private set

    var collisionFlash = false
    var collisionFlashTime = 0L

    val activeObstacles = mutableListOf<RunnerObstacle>()
    private var untilSpawn = 0f
    private var obstacleSequence = 0
    private var elapsedPlaySeconds = 0.0
    private val rng = Random(7319L)

    // 3D Animation & Camera State
    @Volatile var coins = 0
        private set
    @Volatile var upcoming: RunnerWarning? = null
        private set
    private var nextCoin = 0
    private var cameraX = 0f
    private var poseSlide = 0f
    private var fastDrop = false
    private val bodyRoot = FloatArray(16)
    private var runCycle = 0.0f
    private var environmentScroll = 0f
    private var worldScrollZ = 0.0f
    private var lastFrameTimeNanos = 0L

    // Shader Uniforms & Matrices
    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val tempMatrix = FloatArray(16)

    private val lightPos = floatArrayOf(8.0f, 18.0f, -10.0f)
    private val fogColor = floatArrayOf(.63f, .69f, .61f, 1.0f) // Warm jungle ruins mist

    // OpenGL Handles
    private var programHandle = 0
    private var uMVPMatrixHandle = 0
    private var uModelMatrixHandle = 0
    private var uLightPosHandle = 0
    private var uCameraPosHandle = 0
    private var uFogColorHandle = 0
    private var uUseTextureHandle = 0
    private var uTextureHandle = 0
    private var aPositionHandle = 0
    private var aNormalHandle = 0
    private var aColorHandle = 0
    private var aTexCoordHandle = 0

    // Procedural Texture Manager
    val textureManager = Runner3DTextureManager()

    // Meshes: Track & Environment
    private var valleyMesh: GLMesh? = null
    private var woodlandFloor: GLMesh? = null
    private var roadChunkMesh: GLMesh? = null
    private var curbMesh: GLMesh? = null
    private var balustradeMesh: GLMesh? = null
    private var runeLineMesh: GLMesh? = null
    private var pillarMesh: GLMesh? = null
    private var brazierPedestalMesh: GLMesh? = null
    private var brazierBowlMesh: GLMesh? = null
    private var flameBillboardMesh: GLMesh? = null
    private var pyramidMesh: GLMesh? = null
    private var treeTrunkMesh: GLMesh? = null
    private var treeFoliageMesh: GLMesh? = null
    private var coinMesh: GLMesh? = null

    // Meshes: Anatomical Human Adventurer Model
    private var charTorsoMesh: GLMesh? = null
    private var charWaistMesh: GLMesh? = null
    private var charBackpackMesh: GLMesh? = null
    private var charBedrollMesh: GLMesh? = null
    private var charCanteenMesh: GLMesh? = null
    private var charNeckMesh: GLMesh? = null
    private var charHeadMesh: GLMesh? = null
    private var charHatBrimMesh: GLMesh? = null
    private var charHatBandMesh: GLMesh? = null
    private var charHatCrownMesh: GLMesh? = null
    private var charUpperArmMesh: GLMesh? = null
    private var charForearmMesh: GLMesh? = null
    private var charHandMesh: GLMesh? = null
    private var charThighMesh: GLMesh? = null
    private var charShinMesh: GLMesh? = null
    private var charBootMesh: GLMesh? = null
    private var charShadowMesh: GLMesh? = null

    // Meshes: Obstacles
    private var logObstacleMesh: GLMesh? = null
    private var archPillarMesh: GLMesh? = null
    private var archBeamMesh: GLMesh? = null
    private var archGlyphMesh: GLMesh? = null
    private var guideStrip: GLMesh? = null
    private var packTrim: GLMesh? = null
    private var palmMesh: GLMesh? = null
    private var warningPlaque: GLMesh? = null
    private var logBand: GLMesh? = null
    private var totemObstacleMesh: GLMesh? = null

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(fogColor[0], fogColor[1], fogColor[2], 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)

        initShaders()
        listOf(aPositionHandle, aNormalHandle, aColorHandle, aTexCoordHandle).forEach { GLES20.glEnableVertexAttribArray(it) }
        textureManager.initTextures(requireNotNull(resources))
        buildMeshes()
        lastFrameTimeNanos = 0L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / max(1f, height.toFloat())
        // True 3D Perspective Projection (55 degree FOV)
        Matrix.perspectiveM(projectionMatrix, 0, 55.0f, aspect, 0.4f, 160.0f)
    }

    @Synchronized
    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val deltaSeconds = if (lastFrameTimeNanos > 0L) {
            ((now - lastFrameTimeNanos) / 1_000_000_000.0f).coerceIn(0f, 0.15f)
        } else {
            0.016f
        }
        lastFrameTimeNanos = now

        var remaining = deltaSeconds
        while (remaining > 0f) {
            val step = min(remaining, 1f / 90f)
            updateSimulation(step)
            remaining -= step
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(programHandle)

        // Set Light & Fog Uniforms
        GLES20.glUniform3fv(uLightPosHandle, 1, lightPos, 0)
        GLES20.glUniform4fv(uFogColorHandle, 1, fogColor, 0)

        // Third-Person Behind-and-Above Chase Camera (Temple Run Perspective)
        val camX = cameraX * .42f
        val camY = 2.85f + playerY.coerceAtLeast(0f) * .10f
        val camZ = -5.55f

        val lookX = cameraX * .64f
        val lookY = 1.28f
        val lookZ = 12.0f

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        GLES20.glUniform3f(uCameraPosHandle, camX, camY, camZ)

        Matrix.multiplyMM(tempMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(uTextureHandle, 0)
        boundTexture = -1

        // 1. Draw Infinite Procedural Stone Highway with Gold Runes
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, 15f, 112f)
        drawMesh(valleyMesh, modelMatrix, textureManager.valleyTextureId)
        renderTrack(worldScrollZ)

        // 2. Draw Ancient Rainforest Ruins (Pillars, Pyramids, Fire Braziers, Canopy Trees)
        renderEnvironment(environmentScroll)

        // 3. Draw Approaching 3D Obstacles with Distinct Silhouettes
        renderObstacles()

        // 4. Draw Fully Articulated 3D Human Adventurer with Natural Animations
        renderCharacter()
    }

    internal fun updateSimulation(dt: Float) {
        if (!isRunning || isPaused) return

        // 1. Forward World Progression
        environmentScroll = (environmentScroll + runningSpeed * dt) % 84f
        worldScrollZ = (worldScrollZ + runningSpeed * dt) % 16.0f
        val previous = (metersRun * 2.5f).toInt()
        metersRun += runningSpeed * dt
        score += (metersRun * 2.5f).toInt() - previous
        runCycle += dt * 11.0f

        // 2. Smooth Lateral Lane Movement
        val targetX = (1 - targetLane) * 1.8f
        currentLaneX += (targetX - currentLaneX) * (1f - kotlin.math.exp(-15f * dt))
        cameraX += (currentLaneX-cameraX) * (1f-kotlin.math.exp(-7f*dt))

        // 3. Action State Kinematics
        if (isJumping) {
            jumpProgress += dt * (if (fastDrop) 4.8f else 1.35f) // ~0.74 second total jump duration
            if (jumpProgress >= 1.0f) {
                isJumping = false
                jumpProgress = 0f
                playerY = 0f
                isSliding = fastDrop
                slideProgress = 0f
                fastDrop = false
                playerActionState = if (isSliding) RunnerActionState.SLIDING else RunnerActionState.RUNNING
            } else {
                playerY = sin(jumpProgress * Math.PI.toFloat()) * 1.55f
                playerActionState = RunnerActionState.JUMPING
            }
        } else if (isSliding) {
            slideProgress += dt * 1.45f // ~0.69 second total slide duration
            if (slideProgress >= 1.0f) {
                isSliding = false
                slideProgress = 0f
                playerY = 0f
                playerActionState = RunnerActionState.RUNNING
            } else {
                playerY = -0.32f // Duck body low
                playerActionState = RunnerActionState.SLIDING
            }
        } else {
            playerY = 0f
            playerActionState = RunnerActionState.RUNNING
        }

        poseSlide += ((if (isSliding) 1f else 0f) - poseSlide) * (1f-kotlin.math.exp(-19f*dt))
        while (coinMetres(nextCoin) <= metersRun) {
            val lane = coinLane(nextCoin)
            if (kotlin.math.abs(currentLaneX - (1-lane)*1.8f) < .62f && playerY < 1.05f) {
                coins++
                score += 5
                onCoin(nextCoin,lane)
            }
            nextCoin++
        }

        // Reset collision flash after 250ms
        if (collisionFlash && SystemClock.elapsedRealtime() - collisionFlashTime > 250) {
            collisionFlash = false
        }

        // Keep a response window and a short recovery interval between consecutive cues.
        elapsedPlaySeconds += dt.toDouble()
        val nowMs = (elapsedPlaySeconds * 1000).toLong()
        untilSpawn -= dt
        if (untilSpawn <= 0f) {
            untilSpawn += warningSeconds + .9f + rng.nextFloat() * .6f
            val lane = rng.nextInt(3)
            val type = when (rng.nextInt(3)) {
                0 -> RunnerObstacleType.JUMP_HURDLE
                1 -> RunnerObstacleType.SLIDE_ARCH
                else -> RunnerObstacleType.DODGE_ROADBLOCK
            }
            activeObstacles.add(
                RunnerObstacle(
                    obstacleId = ++obstacleSequence,
                    lane = lane,
                    type = type,
                    depth = 0.0f,
                    onsetElapsedRealtime = nowMs,
                    evaluated = false,
                    hasCollided = false,
                    isAvoided = false
                )
            )
        }

        // 5. Update Approaching Obstacles with Frame-Rate Independent Velocity
        var nextWarning: RunnerObstacle? = null
        val iterator = activeObstacles.iterator()
        while (iterator.hasNext()) {
            val obs = iterator.next()
            obs.depth += dt / approachTime

            val obsX = (1 - obs.lane) * 1.8f
            val charX = currentLaneX

            val secondsToContact = (1f - obs.depth) * approachTime
            if (obs.warningAtMs < 0 && secondsToContact <= warningSeconds) {
                obs.warningAtMs = nowMs
                onWarning(obs, secondsToContact)
            }
            if (!obs.evaluated && obs.depth >= 1f) {
                obstaclesEncountered++
                obs.evaluated = true
                obs.passedOutsideLane = kotlin.math.abs(charX - obsX) >= .65f
                val clear = obs.passedOutsideLane || when (obs.type) {
                    RunnerObstacleType.JUMP_HURDLE -> isJumping && playerY > .45f
                    RunnerObstacleType.SLIDE_ARCH -> isSliding
                    RunnerObstacleType.DODGE_ROADBLOCK -> false
                }
                if (clear) {
                    obs.isAvoided = true
                    obstaclesAvoided++
                    score += 50
                    onEventAvoided(obs, obs.reactionMs)
                } else {
                    obs.hasCollided = true
                    obstaclesCollided++
                    collisionFlash = true
                    collisionFlashTime = SystemClock.elapsedRealtime()
                    onEventCollision(obs)
                }
            }
            if (!obs.evaluated && obs.warningAtMs >= 0 && nextWarning == null) nextWarning = obs
            if ((obs.depth-1f)*spawnDistance > 6f) iterator.remove()
        }
        val next = nextWarning
        if (next == null) upcoming = null else {
            val seconds = kotlin.math.ceil((1f-next.depth)*approachTime).toInt()
            val prior = upcoming
            if (prior?.lane != next.lane || prior.type != next.type || prior.secondsLeft != seconds)
                upcoming = RunnerWarning(next.lane, next.type, seconds)
        }
    }

    private fun coinMetres(id: Int) = 10f + (id / 3) * 16f + (id % 3) * 2.3f
    private fun coinLane(id: Int) = when ((id/3)%4) { 1 -> 0; 3 -> 2; else -> 1 }

    // Input Gesture Handlers
    private fun recordReaction(type: RunnerObstacleType? = null) {
        val obstacle = activeObstacles.firstOrNull {
            !it.evaluated && it.warningAtMs >= 0 && it.lane == targetLane && it.reactionMs < 0 && (type == null || it.type == type)
        } ?: return
        obstacle.reactionMs = (elapsedPlaySeconds * 1000).toLong() - obstacle.warningAtMs
    }

    @Synchronized
    fun swipeLeft(): Boolean {
        if (targetLane == 0) return false
        recordReaction()
        targetLane--
        return true
    }

    @Synchronized
    fun swipeRight(): Boolean {
        if (targetLane == 2) return false
        recordReaction()
        targetLane++
        return true
    }

    @Synchronized
    fun jump(): Boolean {
        if (isJumping) return false
        recordReaction(RunnerObstacleType.JUMP_HURDLE)
        isSliding = false
        isJumping = true
        fastDrop = false
        jumpProgress = 0f
        playerActionState = RunnerActionState.JUMPING
        return true
    }

    @Synchronized
    fun slide(): Boolean {
        if (isSliding || fastDrop) return false
        recordReaction(RunnerObstacleType.SLIDE_ARCH)
        if (isJumping) {
            // Mirror the jump phase so a downward swipe descends immediately without teleporting.
            jumpProgress = max(jumpProgress, 1f-jumpProgress)
            fastDrop = true
        } else {
            isSliding = true
            slideProgress = 0f
            playerActionState = RunnerActionState.SLIDING
        }
        return true
    }

    @Synchronized
    fun resetTrial() {
        lastFrameTimeNanos = 0L
        activeObstacles.clear()
        nextCoin = 0
        coins = 0
        upcoming = null
        poseSlide = 0f
        fastDrop = false
        cameraX = 0f
        targetLane = 1
        currentLaneX = 0f
        playerY = 0f
        isJumping = false
        jumpProgress = 0f
        isSliding = false
        slideProgress = 0f
        score = 0
        metersRun = 0f
        obstaclesEncountered = 0
        obstaclesAvoided = 0
        obstaclesCollided = 0
        collisionFlash = false
        untilSpawn = 0f
        rng.setSeed(7319L)
        obstacleSequence = 0
        elapsedPlaySeconds = 0.0
        runCycle = 0f
        environmentScroll = 0f
        worldScrollZ = 0f
        playerActionState = RunnerActionState.RUNNING
    }

    // =========================================================================
    // 3D RENDERING PIPELINE
    // =========================================================================

    private fun renderTrack(scrollZ: Float) {
        val chunkLength = 16.0f
        val numChunks = 7

        for (i in -1 until numChunks) {
            val zPos = i * chunkLength - scrollZ

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, 0f, -.15f, zPos + chunkLength / 2f)
            drawMesh(woodlandFloor, modelMatrix, textureManager.floorTextureId)

            // 1. Textured Stone Highway Slab (3 Lanes x 1.8m = 5.4m wide)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, 0f, 0f, zPos + chunkLength / 2f)
            drawMesh(roadChunkMesh, modelMatrix, textureManager.roadTextureId)

            // 2. Left & Right Raised Mossy Curbstones
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, -2.85f, 0.14f, zPos + chunkLength / 2f)
            drawMesh(curbMesh, modelMatrix, textureManager.pillarTextureId)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, 2.85f, 0.14f, zPos + chunkLength / 2f)
            drawMesh(curbMesh, modelMatrix, textureManager.pillarTextureId)

            // 3. Ancient Stone Balustrades along the Chasm
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, -3.10f, 0.50f, zPos + chunkLength / 2f)
            drawMesh(balustradeMesh, modelMatrix, textureManager.pillarTextureId)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, 3.10f, 0.50f, zPos + chunkLength / 2f)
            drawMesh(balustradeMesh, modelMatrix, textureManager.pillarTextureId)

            // 4. Carved Amber Rune Lane Divider Strips
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, -0.90f, 0.113f, zPos + chunkLength / 2f)
            drawMesh(runeLineMesh, modelMatrix, 0)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, 0.90f, 0.113f, zPos + chunkLength / 2f)
            drawMesh(runeLineMesh, modelMatrix, 0)
        }
    }

    private fun renderEnvironment(scrollZ: Float) {
        val spacing = 14.0f
        val numDecor = 7

        for (i in -1 until numDecor) {
            val zPos = i * spacing - scrollZ % spacing
            val segment = i + (scrollZ / spacing).toInt()

            if (Math.floorMod(segment, 3) != 1) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, -5.1f, 1.85f, zPos)
                Matrix.scaleM(modelMatrix, 0, 1f, .88f, 1f)
                drawMesh(pillarMesh, modelMatrix, textureManager.pillarTextureId)

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, 5.4f, 1.38f, zPos+4.5f)
                Matrix.scaleM(modelMatrix, 0, 1.2f, .65f, 1.2f)
                drawMesh(pillarMesh, modelMatrix, textureManager.pillarTextureId)
            }
            if (zPos < 45f) {
            // Ancient Stone Fire Braziers with Flickering Flames
            val brazierZ = zPos + spacing * 0.25f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, -3.5f, 0.7f, brazierZ)
            drawMesh(brazierPedestalMesh, modelMatrix, textureManager.pillarTextureId)
            Matrix.translateM(modelMatrix, 0, 0f, 0.7f, 0f)
            drawMesh(brazierBowlMesh, modelMatrix, 0)

            // Animated Flame Billboard (Face the camera)
            val flameFlicker = 1.0f + sin(runCycle * 4.0f + segment) * 0.15f
            Matrix.translateM(modelMatrix, 0, 0f, 0.45f, 0f)
            Matrix.scaleM(modelMatrix, 0, flameFlicker, flameFlicker, 1.0f)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
            drawMesh(flameBillboardMesh, modelMatrix, textureManager.fireTextureId)
            GLES20.glDisable(GLES20.GL_BLEND)
            }

            // Reduce sub-pixel detail in the far field.
            // Distant Stepped Mayan Pyramids
            if (segment % 2 == 0) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, -19.0f, 0f, zPos + 12f)
                drawMesh(pyramidMesh, modelMatrix, textureManager.pillarTextureId)

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, 21.0f, 0f, zPos + 22f)
                drawMesh(pyramidMesh, modelMatrix, textureManager.pillarTextureId)
            }

            for (side in -1..1 step 2) {
                val variety = Math.floorMod(segment*5 + side*2, 6)
                val palm = variety % 2 == 0
                val treeHeight = if (palm) .76f else .86f + .07f*variety
                val x = side * (7.4f + .85f*variety)
                val z = zPos + if (side < 0) 2f else 8f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, x, treeHeight*4.2f, z)
                Matrix.scaleM(modelMatrix, 0, if (palm) .42f else .75f, treeHeight, if (palm) .42f else .75f)
                drawMesh(treeTrunkMesh, modelMatrix, textureManager.barkTextureId)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, x, treeHeight*8.3f, z)
                Matrix.rotateM(modelMatrix, 0, variety*53f, 0f,1f,0f)
                val crownScale = if (palm) 3.5f else .87f
                Matrix.scaleM(modelMatrix,0,crownScale,crownScale,crownScale)
                drawMesh(if (palm) palmMesh else treeFoliageMesh, modelMatrix, 0)
                if (zPos < 53f) {
                    Matrix.setIdentityM(modelMatrix,0)
                    Matrix.translateM(modelMatrix,0,side*(3.85f + .19f*variety),.04f,z+3f)
                    Matrix.rotateM(modelMatrix,0,variety*47f,0f,1f,0f)
                    Matrix.scaleM(modelMatrix,0,1.18f,1.75f,1.18f)
                    drawMesh(palmMesh,modelMatrix,0)
                }
            }
        }
        // Each visible coin is the same item the simulation tests at the player plane.
        var id = nextCoin
        while (coinMetres(id)-metersRun < 48f) {
            val z = coinMetres(id)-metersRun
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix,0,(1-coinLane(id))*1.8f,.81f + sin(runCycle+id)*.06f,z)
            Matrix.rotateM(modelMatrix,0,runCycle*16f+id*28f,0f,1f,0f)
            Matrix.rotateM(modelMatrix,0,90f,1f,0f,0f)
            drawMesh(coinMesh,modelMatrix,textureManager.coinTextureId)
            id++
        }
    }

    private fun renderObstacles() {
        for (obs in activeObstacles) {
            val obsZ = spawnDistance * (1.0f - obs.depth)
            val obsX = (1 - obs.lane) * 1.8f

            // Reflective approach marks give each obstacle a footprint before its silhouette gets large.
            for (n in 1..3) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, obsX, .126f, obsZ - 1.4f*n)
                Matrix.scaleM(modelMatrix, 0, 1f - n*.12f, 1f, 1f)
                drawMesh(guideStrip, modelMatrix, 0)
            }
            // The signs are attached to the hazard and have different shapes as well as colors.
            val signHeight = when (obs.type) {
                RunnerObstacleType.JUMP_HURDLE -> .88f
                RunnerObstacleType.SLIDE_ARCH -> 1.55f
                RunnerObstacleType.DODGE_ROADBLOCK -> 2.03f
            }
            Matrix.setIdentityM(modelMatrix,0)
            Matrix.translateM(modelMatrix,0,obsX,signHeight,obsZ-.65f)
            drawMesh(warningPlaque,modelMatrix,textureManager.signFor(obs.type))
            when (obs.type) {
                RunnerObstacleType.JUMP_HURDLE -> {
                    // Fallen Mossy Tree Trunk Log across lane (Hurdle: Leap over!)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, obsX, 0.35f, obsZ)
                    Matrix.rotateM(modelMatrix, 0, 90f, 0f, 0f, 1f) // Lay log horizontally across lane
                    drawMesh(logObstacleMesh, modelMatrix, textureManager.barkTextureId)
                    for (side in -1..1 step 2) {
                        Matrix.setIdentityM(modelMatrix,0)
                        Matrix.translateM(modelMatrix,0,obsX+side*.60f,.35f,obsZ)
                        Matrix.rotateM(modelMatrix,0,90f,0f,0f,1f)
                        drawMesh(logBand,modelMatrix,0)
                    }
                }
                RunnerObstacleType.SLIDE_ARCH -> {
                    // Ancient Ruined Stone Archway with Glowing Golden Glyphs (Overhead: Slide under!)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, obsX - 0.90f, .88f, obsZ)
                    drawMesh(archPillarMesh, modelMatrix, textureManager.pillarTextureId)

                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, obsX + 0.90f, .88f, obsZ)
                    drawMesh(archPillarMesh, modelMatrix, textureManager.pillarTextureId)

                    // Overhead lintel beam (1.23 m of clearance)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, obsX, 1.48f, obsZ)
                    drawMesh(archBeamMesh, modelMatrix, textureManager.pillarTextureId)

                    // Front Lintel Inscription with glowing glyphs
                    Matrix.translateM(modelMatrix, 0, 0f, 0f, -0.26f)
                    drawMesh(archGlyphMesh, modelMatrix, textureManager.archTextureId)
                }
                RunnerObstacleType.DODGE_ROADBLOCK -> {
                    // Giant Aztec Totem Idol Monolith with Glowing Amber Eyes (Dodge lane!)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, obsX, 1.50f, obsZ)
                    drawMesh(totemObstacleMesh, modelMatrix, textureManager.totemTextureId)
                }
            }
        }
    }

    private fun renderCharacter() {
        val charZ = 0.0f
        val charX = currentLaneX
        // Torso vertical bounce during running stride
        val strideBob = if (!isJumping && !isSliding) sin(runCycle * 2.0f) * 0.04f else 0.0f
        val charY = playerY + 1.08f + strideBob

        // Dynamic Lateral Banking Roll Angle during lane transitions
        val bankingAngle = (1 - targetLane - (currentLaneX / 1.8f)) * -16.0f

        // 1. Dynamic Decoupled Ground Contact Shadow
        val shadowScale = if (isJumping) {
            (1.0f - (playerY / 1.55f) * 0.55f).coerceAtLeast(0.35f)
        } else if (isSliding) {
            1.45f
        } else {
            1.0f
        }
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, charX, 0.124f, charZ)
        Matrix.scaleM(modelMatrix, 0, shadowScale, 1.0f, shadowScale)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE_MINUS_SRC_ALPHA)
        Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
        drawMesh(charShadowMesh, modelMatrix, textureManager.shadowTextureId)
        GLES20.glDisable(GLES20.GL_BLEND)

        // 2. Character Root Transformation
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, charX, charY, charZ)
        Matrix.rotateM(modelMatrix, 0, bankingAngle, 0f, 0f, 1f) // Roll into turn

        Matrix.translateM(modelMatrix,0,0f,-.18f*poseSlide,0f)
        Matrix.rotateM(modelMatrix,0,11f + 39f*poseSlide,1f,0f,0f)
        modelMatrix.copyInto(bodyRoot)

        // --- UPPER BODY ---
        // Athletic Sculpted Torso & Weathered Explorer Leather Jacket
        drawMesh(charTorsoMesh, modelMatrix, textureManager.jacketBackTextureId)

        // Waist & Leather Utility Belt with Pouches
        Matrix.translateM(modelMatrix, 0, 0f, -0.32f, 0f)
        drawMesh(charWaistMesh, modelMatrix, textureManager.jacketBackTextureId)
        Matrix.translateM(modelMatrix, 0, 0f, 0.32f, 0f) // Reset waist

        // Expedition Backpack mounted on back (-Z facing chase camera)
        Matrix.translateM(modelMatrix, 0, 0f, 0.04f, -0.22f)
        drawMesh(charBackpackMesh, modelMatrix, textureManager.packTextureId)
        for (side in -1..1 step 2) {
            Matrix.translateM(modelMatrix, 0, side*.124f,0f,-.104f)
            drawMesh(packTrim, modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, -side*.124f,0f,.104f)
        }

        // Horizontal Rolled Olive Bedroll Lashed to Bottom of Backpack (Along X-axis!)
        Matrix.translateM(modelMatrix, 0, 0f, -0.22f, -0.02f)
        Matrix.rotateM(modelMatrix, 0, 90f, 0f, 0f, 1f)
        drawMesh(charBedrollMesh, modelMatrix, 0)
        Matrix.rotateM(modelMatrix, 0, -90f, 0f, 0f, 1f)

        // Bronze Canteen on Side of Backpack
        Matrix.translateM(modelMatrix, 0, 0.22f, 0.18f, 0.02f)
        drawMesh(charCanteenMesh, modelMatrix, 0)
        bodyRoot.copyInto(modelMatrix)
        Matrix.translateM(modelMatrix, 0, 0f, 0.255f, 0f)
        drawMesh(charNeckMesh, modelMatrix, textureManager.skinTextureId)

        // Sculpted Cranium with Dark Adventurer Hair (Viewed from Behind)
        Matrix.translateM(modelMatrix, 0, 0f, 0.13f, 0f)
        drawMesh(charHeadMesh, modelMatrix, textureManager.hairTextureId)

        // Explorer Fedora Hat: Wide Curved Elliptical Brim, Band & Creased Crown
        Matrix.translateM(modelMatrix, 0, 0f, 0.10f, 0f)
        drawMesh(charHatBrimMesh, modelMatrix, textureManager.hatTextureId)
        Matrix.translateM(modelMatrix, 0, 0f, 0.02f, 0f)
        drawMesh(charHatBandMesh, modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, 0.07f, 0f)
        drawMesh(charHatCrownMesh, modelMatrix, textureManager.hatTextureId)

        // Each segment is centered on its mesh origin. Pivot at the joint, then move to its middle.
        val stride = sin(runCycle)
        for (side in -1..1 step 2) {
            val phase = stride * side
            bodyRoot.copyInto(modelMatrix)
            Matrix.translateM(modelMatrix, 0, side * .26f, .18f, 0f)
            val armAngle = when { isJumping -> -38f; isSliding -> side * 38f; else -> phase * 35f }
            Matrix.rotateM(modelMatrix, 0, armAngle, 1f, 0f, 0f)
            Matrix.translateM(modelMatrix, 0, 0f, -.14f, 0f)
            drawMesh(charUpperArmMesh, modelMatrix, textureManager.jacketBackTextureId)
            Matrix.translateM(modelMatrix, 0, 0f, -.14f, 0f)
            Matrix.rotateM(modelMatrix, 0, if (isSliding) -22f else -65f, 1f, 0f, 0f)
            Matrix.translateM(modelMatrix, 0, 0f, -.13f, 0f)
            drawMesh(charForearmMesh, modelMatrix, textureManager.skinTextureId)
            Matrix.translateM(modelMatrix, 0, 0f, -.14f, 0f)
            drawMesh(charHandMesh, modelMatrix, textureManager.bootsTextureId)

            bodyRoot.copyInto(modelMatrix)
            Matrix.translateM(modelMatrix, 0, side * .12f, -.28f, 0f)
            val hip = when { isJumping -> -40f + side * 16f; isSliding -> -120f + side * 25f; else -> -phase * 35f }
            Matrix.rotateM(modelMatrix, 0, hip, 1f, 0f, 0f)
            Matrix.translateM(modelMatrix, 0, 0f, -.19f, 0f)
            drawMesh(charThighMesh, modelMatrix, textureManager.pantsTextureId)
            Matrix.translateM(modelMatrix, 0, 0f, -.19f, 0f)
            val knee = when { isJumping -> 58f; isSliding -> 42f + side * 24f; else -> max(0f, phase * 64f) }
            Matrix.rotateM(modelMatrix, 0, knee, 1f, 0f, 0f)
            Matrix.translateM(modelMatrix, 0, 0f, -.18f, 0f)
            drawMesh(charShinMesh, modelMatrix, textureManager.pantsTextureId)
            Matrix.translateM(modelMatrix, 0, 0f, -.17f, .045f)
            drawMesh(charBootMesh, modelMatrix, textureManager.bootsTextureId)
        }
    }

    private var boundTexture = -1

    private fun drawMesh(mesh: GLMesh?, modelMat: FloatArray, textureId: Int) {
        if (mesh == null) return

        GLES20.glUniformMatrix4fv(uModelMatrixHandle, 1, false, modelMat, 0)
        Matrix.multiplyMM(mvpMatrix, 0, tempMatrix, 0, modelMat, 0)
        GLES20.glUniformMatrix4fv(uMVPMatrixHandle, 1, false, mvpMatrix, 0)
        if (boundTexture != textureId) {
            GLES20.glUniform1i(uUseTextureHandle, when { mesh === valleyMesh || mesh === warningPlaque -> 2; mesh === coinMesh -> 3; textureId > 0 -> 1; else -> 0 })
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (textureId > 0) textureId else textureManager.whiteTextureId)
            boundTexture = textureId
        }
        mesh.draw(aPositionHandle, aNormalHandle, aColorHandle, aTexCoordHandle)
    }

    // =========================================================================
    // SHADERS & PROCEDURAL GEOMETRY BUILDER
    // =========================================================================

    private fun initShaders() {
        val vertexShaderCode = """
            uniform mat4 uMVPMatrix;
            uniform mat4 uModelMatrix;
            uniform vec3 uLightPos;
            uniform vec3 uCameraPos;
            
            attribute vec4 aPosition;
            attribute vec3 aNormal;
            attribute vec4 aColor;
            attribute vec2 aTexCoord;
            
            varying vec4 vColor;
            varying vec2 vTexCoord;
            varying float vFogFactor;
            
            void main() {
                vec4 worldPos = uModelMatrix * aPosition;
                gl_Position = uMVPMatrix * aPosition;
                vTexCoord = aTexCoord;
                
                // Directional Sunlight + Ambient Lighting
                vec3 normal = normalize(mat3(uModelMatrix) * aNormal);
                vec3 lightDir = normalize(uLightPos - worldPos.xyz);
                float diff = max(dot(normal, lightDir), 0.0);
                
                vec3 ambient = mix(vec3(0.28, 0.34, 0.33), vec3(0.63, 0.65, 0.55), normal.y * 0.5 + 0.5);
                vec3 rim = vec3(0.18, 0.13, 0.07) * pow(1.0 - abs(dot(normal, normalize(uCameraPos - worldPos.xyz))), 3.0);
                vec3 diffuse = vec3(1.08, 0.89, 0.64) * diff * 0.82;
                
                vColor = vec4(aColor.rgb * (ambient + diffuse + rim), aColor.a);
                
                // Realistic Exponential Atmospheric Fog
                float dist = length(uCameraPos - worldPos.xyz);
                vFogFactor = clamp((dist - 14.0) / 75.0, 0.0, 1.0);
            }
        """.trimIndent()

        val fragmentShaderCode = """
            precision mediump float;
            
            uniform sampler2D uTexture;
            uniform int uUseTexture;
            uniform vec4 uFogColor;
            
            varying vec4 vColor;
            varying vec2 vTexCoord;
            varying float vFogFactor;
            
            void main() {
                if (uUseTexture == 2) {
                    gl_FragColor = texture2D(uTexture, vTexCoord);
                    return;
                }
                vec4 texColor = (uUseTexture > 0) ? texture2D(uTexture, vTexCoord) : vec4(1.0);
                if (texColor.a < 0.025) discard;
                vec4 finalColor = vColor * texColor;
                if (uUseTexture == 3) finalColor.rgb = mix(finalColor.rgb, texColor.rgb, 0.65);
                gl_FragColor = vec4(mix(finalColor.rgb, uFogColor.rgb, vFogFactor), finalColor.a);
            }
        """.trimIndent()

        val vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, vertexShaderCode)
        val fragmentShader = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentShaderCode)

        programHandle = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, vertexShader)
            GLES20.glAttachShader(it, fragmentShader)
            GLES20.glLinkProgram(it)
        }

        uMVPMatrixHandle = GLES20.glGetUniformLocation(programHandle, "uMVPMatrix")
        uModelMatrixHandle = GLES20.glGetUniformLocation(programHandle, "uModelMatrix")
        uLightPosHandle = GLES20.glGetUniformLocation(programHandle, "uLightPos")
        uCameraPosHandle = GLES20.glGetUniformLocation(programHandle, "uCameraPos")
        uFogColorHandle = GLES20.glGetUniformLocation(programHandle, "uFogColor")
        uUseTextureHandle = GLES20.glGetUniformLocation(programHandle, "uUseTexture")
        uTextureHandle = GLES20.glGetUniformLocation(programHandle, "uTexture")

        aPositionHandle = GLES20.glGetAttribLocation(programHandle, "aPosition")
        aNormalHandle = GLES20.glGetAttribLocation(programHandle, "aNormal")
        aColorHandle = GLES20.glGetAttribLocation(programHandle, "aColor")
        aTexCoordHandle = GLES20.glGetAttribLocation(programHandle, "aTexCoord")
    }

    private fun buildMeshes() {
        valleyMesh = MeshBuilder.createBillboardQuad(160f, 135f)
        woodlandFloor = MeshBuilder.createTexturedBox(70f,.22f,16f,6f,1.5f,.78f,.85f,.76f,1f)
        guideStrip = MeshBuilder.createTexturedBox(1.4f,.018f,.14f,1f,1f,.18f,.65f,.69f,1f)
        palmMesh = MeshBuilder.createFronds()
        warningPlaque = MeshBuilder.createBillboardQuad(.63f,.44f)
        logBand = MeshBuilder.createTaperedLimb(.336f,.336f,.10f,12,.91f,.71f,.38f,1f)
        packTrim = MeshBuilder.createTexturedBox(.04f,.37f,.025f,1f,1f,.78f,.56f,.31f,1f)
        // Track: Stone Highway Slab (3 Lanes x 1.8m = 5.4m wide, 16m long)
        roadChunkMesh = MeshBuilder.createTexturedBox(
            width = 5.4f, height = 0.20f, depth = 16.0f,
            uTiles = 1.5f, vTiles = 4f,
            r = .64f, g = .75f, b = .85f, a = 1.0f
        )

        // Curbstones
        curbMesh = MeshBuilder.createTexturedBox(
            width = 0.35f, height = 0.40f, depth = 16.0f,
            uTiles = 1f, vTiles = 8f,
            r = 0.85f, g = 0.82f, b = 0.78f, a = 1.0f
        )

        // Stone Balustrades along edge
        balustradeMesh = MeshBuilder.createTexturedBox(
            width = 0.20f, height = 0.75f, depth = 16.0f,
            uTiles = 1f, vTiles = 6f,
            r = 0.80f, g = 0.78f, b = 0.75f, a = 1.0f
        )

        // Golden Rune Lane Divider Inlays
        runeLineMesh = MeshBuilder.createTexturedBox(
            width = 0.08f, height = 0.02f, depth = 16.0f,
            uTiles = 1f, vTiles = 16f,
            r = .63f, g = .50f, b = .30f, a = 1.0f
        )

        // Mayan Monolith Pillars with Glyphs
        pillarMesh = MeshBuilder.createTexturedBox(
            width = 1.20f, height = 4.80f, depth = 1.20f,
            uTiles = 1f, vTiles = 3f,
            r = 0.90f, g = 0.90f, b = 0.90f, a = 1.0f
        )

        // Stepped Mayan Pyramids
        pyramidMesh = MeshBuilder.createPyramidTier(
            baseWidth = 18.0f, height = 9.0f,
            r = 0.72f, g = 0.70f, b = 0.65f, a = 1.0f
        )

        // Stone Torch Braziers
        brazierPedestalMesh = MeshBuilder.createTexturedBox(
            width = 0.70f, height = 1.40f, depth = 0.70f,
            uTiles = 1f, vTiles = 2f,
            r = 0.75f, g = 0.75f, b = 0.75f, a = 1.0f
        )
        brazierBowlMesh = MeshBuilder.createTaperedLimb(
            topRadius = 0.48f, bottomRadius = 0.28f, height = 0.35f, segments = 10,
            r = 0.45f, g = 0.32f, b = 0.20f, a = 1.0f
        )
        flameBillboardMesh = MeshBuilder.createBillboardQuad(
            width = 0.85f, height = 1.10f
        )

        // Collectible 3D Golden Temple Coin (Double-sided disk medallion with gold glyphs)
        coinMesh = MeshBuilder.createCappedCylinder(
            topRadiusX = 0.26f, topRadiusZ = 0.26f,
            bottomRadiusX = 0.26f, bottomRadiusZ = 0.26f,
            height = 0.05f, segments = 16,
            r = 1.0f, g = 0.90f, b = 0.30f, a = 1.0f,
            withTopCap = true, withBottomCap = true
        )

        // Rainforest Trees (Banyan Trunk & Dense Canopy)
        treeTrunkMesh = MeshBuilder.createTaperedLimb(
            topRadius = 0.70f, bottomRadius = 0.95f, height = 8.5f, segments = 10,
            r = 0.85f, g = 0.70f, b = 0.55f, a = 1.0f
        )
        treeFoliageMesh = MeshBuilder.createCanopy()

        // =====================================================================
        // ANATOMICAL HUMAN ADVENTURER EXPLORER MESHES
        // =====================================================================

        // 1. Athletic V-Tapered Torso (Shoulders 0.52m -> Waist 0.36m)
        charTorsoMesh = MeshBuilder.createAnatomicalTorso(
            shoulderWidth = 0.52f, waistWidth = 0.38f, height = 0.44f,
            chestDepth = 0.30f, waistDepth = 0.22f,
            r = 0.95f, g = 0.90f, b = 0.85f, a = 1.0f
        )

        // 2. Waist & Utility Belt
        charWaistMesh = MeshBuilder.createTexturedBox(
            width = 0.40f, height = 0.22f, depth = 0.22f,
            uTiles = 1f, vTiles = 1f,
            r = 0.90f, g = 0.85f, b = 0.80f, a = 1.0f
        )

        // 3. Expedition Backpack mounted on back
        charBackpackMesh = MeshBuilder.createTexturedBox(
            width = 0.38f, height = 0.42f, depth = 0.20f,
            uTiles = 1f, vTiles = 1f,
            r = .96f, g = .96f, b = .95f, a = 1.0f
        )

        // 4. Horizontal Rolled Olive Bedroll Lashed to Bottom of Backpack
        charBedrollMesh = MeshBuilder.createCappedCylinder(
            topRadiusX = 0.08f, topRadiusZ = 0.08f,
            bottomRadiusX = 0.08f, bottomRadiusZ = 0.08f,
            height = 0.44f, segments = 10,
            r = 0.24f, g = 0.40f, b = 0.20f, a = 1.0f, // Olive canvas
            withTopCap = true, withBottomCap = true
        )

        // 5. Bronze Canteen on Side of Backpack
        charCanteenMesh = MeshBuilder.createCappedCylinder(
            topRadiusX = 0.07f, topRadiusZ = 0.07f,
            bottomRadiusX = 0.08f, bottomRadiusZ = 0.08f,
            height = 0.16f, segments = 8,
            r = 0.68f, g = 0.48f, b = 0.25f, a = 1.0f,
            withTopCap = true, withBottomCap = true
        )

        // 6. Natural Human Proportioned Neck
        charNeckMesh = MeshBuilder.createCappedCylinder(
            topRadiusX = 0.08f, topRadiusZ = 0.08f,
            bottomRadiusX = 0.09f, bottomRadiusZ = 0.09f,
            height = 0.12f, segments = 10,
            r = 0.95f, g = 0.90f, b = 0.85f, a = 1.0f,
            withTopCap = true, withBottomCap = true
        )

        // 7. Sculpted Human Cranium with Dark Adventurer Hair (Elliptical anatomical cranium)
        charHeadMesh = MeshBuilder.createCappedCylinder(
            topRadiusX = 0.115f, topRadiusZ = 0.135f,
            bottomRadiusX = 0.110f, bottomRadiusZ = 0.130f,
            height = 0.22f, segments = 14,
            r = 0.95f, g = 0.90f, b = 0.85f, a = 1.0f,
            withTopCap = true, withBottomCap = true
        )

        // 8. Explorer Fedora Hat: Wide Curved Elliptical Brim, Leather Band & Creased Crown
        charHatBrimMesh = MeshBuilder.createCappedCylinder(
            topRadiusX = 0.36f, topRadiusZ = 0.42f,
            bottomRadiusX = 0.36f, bottomRadiusZ = 0.42f,
            height = 0.025f, segments = 16,
            r = 0.90f, g = 0.85f, b = 0.80f, a = 1.0f,
            withTopCap = true, withBottomCap = true
        )
        charHatBandMesh = MeshBuilder.createCappedCylinder(
            topRadiusX = 0.132f, topRadiusZ = 0.152f,
            bottomRadiusX = 0.132f, bottomRadiusZ = 0.152f,
            height = 0.035f, segments = 14,
            r = 0.22f, g = 0.15f, b = 0.09f, a = 1.0f,
            withTopCap = true, withBottomCap = true
        )
        charHatCrownMesh = MeshBuilder.createCappedCylinder(
            topRadiusX = 0.10f, topRadiusZ = 0.13f,
            bottomRadiusX = 0.13f, bottomRadiusZ = 0.15f,
            height = 0.15f, segments = 14,
            r = 0.95f, g = 0.90f, b = 0.85f, a = 1.0f,
            withTopCap = true, withBottomCap = true
        )

        // 9. Articulated Muscular Arms (Tapered Upper Arm, Forearm, Explorer Glove)
        charUpperArmMesh = MeshBuilder.createTaperedLimb(
            topRadius = 0.085f, bottomRadius = 0.070f, height = 0.28f, segments = 8,
            r = 0.90f, g = 0.85f, b = 0.80f, a = 1.0f
        )
        charForearmMesh = MeshBuilder.createTaperedLimb(
            topRadius = 0.070f, bottomRadius = 0.055f, height = 0.26f, segments = 8,
            r = 0.95f, g = 0.90f, b = 0.85f, a = 1.0f
        )
        charHandMesh = MeshBuilder.createTexturedBox(
            width = 0.08f, height = 0.10f, depth = 0.07f,
            uTiles = 1f, vTiles = 1f,
            r = 0.32f, g = 0.22f, b = 0.14f, a = 1.0f
        )

        // 10. Articulated Athletic Legs (Tapered Thigh, Calf, Trekking Boot)
        charThighMesh = MeshBuilder.createTaperedLimb(
            topRadius = 0.115f, bottomRadius = 0.085f, height = 0.38f, segments = 8,
            r = 0.90f, g = 0.88f, b = 0.82f, a = 1.0f
        )
        charShinMesh = MeshBuilder.createTaperedLimb(
            topRadius = 0.085f, bottomRadius = 0.070f, height = 0.36f, segments = 8,
            r = 0.90f, g = 0.88f, b = 0.82f, a = 1.0f
        )
        charBootMesh = MeshBuilder.createTexturedBox(
            width = 0.16f, height = 0.15f, depth = 0.26f,
            uTiles = 1f, vTiles = 1f,
            r = 0.90f, g = 0.85f, b = 0.80f, a = 1.0f
        )

        charShadowMesh = MeshBuilder.createBillboardQuad(1.12f, 1.65f)

        // =====================================================================
        // OBSTACLES
        // =====================================================================

        // 1. Fallen Mossy Log across lane (Jump hurdle)
        logObstacleMesh = MeshBuilder.createCappedCylinder(
            topRadiusX = 0.32f, topRadiusZ = 0.32f,
            bottomRadiusX = 0.32f, bottomRadiusZ = 0.32f,
            height = 1.70f, segments = 12,
            r = 0.90f, g = 0.88f, b = 0.85f, a = 1.0f,
            withTopCap = true, withBottomCap = true
        )

        // 2. Ruined Stone Archway (Slide under)
        archPillarMesh = MeshBuilder.createTexturedBox(
            width = 0.30f, height = 1.76f, depth = 0.40f,
            uTiles = 1f, vTiles = 2f,
            r = 0.80f, g = 0.82f, b = 0.80f, a = 1.0f
        )
        archBeamMesh = MeshBuilder.createTexturedBox(
            width = 2.10f, height = 0.50f, depth = 0.50f,
            uTiles = 2f, vTiles = 1f,
            r = 0.85f, g = 0.87f, b = 0.85f, a = 1.0f
        )
        archGlyphMesh = MeshBuilder.createBillboardQuad(
            width = 1.90f, height = 0.44f
        )

        // 3. Giant Aztec Totem Idol (Dodge lane)
        totemObstacleMesh = MeshBuilder.createTexturedBox(
            width = 1.60f, height = 3.0f, depth = 1.20f,
            uTiles = 1f, vTiles = 1f,
            r = 0.95f, g = 0.95f, b = 0.95f, a = 1.0f
        )
    }

    private fun loadShader(type: Int, shaderCode: String): Int {
        return GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, shaderCode)
            GLES20.glCompileShader(shader)
        }
    }
}

/**
 * 3D Textured Mesh Representation for OpenGL ES
 */
class GLMesh(vertices: FloatBuffer, indices: ShortBuffer, private val indexCount: Int) {
    // Recreated by buildMeshes whenever the surface obtains a new GL context.
    private val buffers = IntArray(2)
    init {
        GLES20.glGenBuffers(2, buffers, 0)
        vertices.position(0)
        indices.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffers[0])
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, vertices.remaining() * 4, vertices, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, indices.remaining() * 2, indices, GLES20.GL_STATIC_DRAW)
    }

    fun draw(posHandle: Int, normalHandle: Int, colorHandle: Int, texCoordHandle: Int) {
        val stride = 12 * 4
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffers[0])
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, stride, 0)
        GLES20.glVertexAttribPointer(normalHandle, 3, GLES20.GL_FLOAT, false, stride, 12)
        GLES20.glVertexAttribPointer(colorHandle, 4, GLES20.GL_FLOAT, false, stride, 24)
        GLES20.glVertexAttribPointer(texCoordHandle, 2, GLES20.GL_FLOAT, false, stride, 40)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, 0)
    }
}

/**
 * Procedural 3D Mesh Generator for OpenGL ES Vertex/Index Buffers
 */
object MeshBuilder {

    fun createTexturedBox(
        width: Float, height: Float, depth: Float,
        uTiles: Float = 1f, vTiles: Float = 1f,
        r: Float, g: Float, b: Float, a: Float
    ): GLMesh {
        val w = width / 2f
        val h = height / 2f
        val d = depth / 2f

        // 6 Faces x 4 Vertices = 24 Vertices (pos:3, norm:3, col:4, uv:2)
        val vertices = floatArrayOf(
            // Front (+Z)
            -w, -h,  d,  0f, 0f, 1f,  r, g, b, a,  0f, vTiles,
             w, -h,  d,  0f, 0f, 1f,  r, g, b, a,  uTiles, vTiles,
             w,  h,  d,  0f, 0f, 1f,  r, g, b, a,  uTiles, 0f,
            -w,  h,  d,  0f, 0f, 1f,  r, g, b, a,  0f, 0f,
            // Back (-Z)
             w, -h, -d,  0f, 0f, -1f, r * 0.90f, g * 0.90f, b * 0.90f, a,  0f, vTiles,
            -w, -h, -d,  0f, 0f, -1f, r * 0.90f, g * 0.90f, b * 0.90f, a,  uTiles, vTiles,
            -w,  h, -d,  0f, 0f, -1f, r * 0.90f, g * 0.90f, b * 0.90f, a,  uTiles, 0f,
             w,  h, -d,  0f, 0f, -1f, r * 0.90f, g * 0.90f, b * 0.90f, a,  0f, 0f,
            // Top (+Y)
            -w,  h,  d,  0f, 1f, 0f,  r * 1.15f, g * 1.15f, b * 1.15f, a,  0f, vTiles,
             w,  h,  d,  0f, 1f, 0f,  r * 1.15f, g * 1.15f, b * 1.15f, a,  uTiles, vTiles,
             w,  h, -d,  0f, 1f, 0f,  r * 1.15f, g * 1.15f, b * 1.15f, a,  uTiles, 0f,
            -w,  h, -d,  0f, 1f, 0f,  r * 1.15f, g * 1.15f, b * 1.15f, a,  0f, 0f,
            // Bottom (-Y)
            -w, -h, -d,  0f, -1f, 0f, r * 0.70f, g * 0.70f, b * 0.70f, a,  0f, 0f,
             w, -h, -d,  0f, -1f, 0f, r * 0.70f, g * 0.70f, b * 0.70f, a,  1f, 0f,
             w, -h,  d,  0f, -1f, 0f, r * 0.70f, g * 0.70f, b * 0.70f, a,  1f, 1f,
            -w, -h,  d,  0f, -1f, 0f, r * 0.70f, g * 0.70f, b * 0.70f, a,  0f, 1f,
            // Left (-X)
            -w, -h, -d, -1f, 0f, 0f,  r * 0.80f, g * 0.80f, b * 0.80f, a,  0f, vTiles,
            -w, -h,  d, -1f, 0f, 0f,  r * 0.80f, g * 0.80f, b * 0.80f, a,  uTiles, vTiles,
            -w,  h,  d, -1f, 0f, 0f,  r * 0.80f, g * 0.80f, b * 0.80f, a,  uTiles, 0f,
            -w,  h, -d, -1f, 0f, 0f,  r * 0.80f, g * 0.80f, b * 0.80f, a,  0f, 0f,
            // Right (+X)
             w, -h,  d,  1f, 0f, 0f,  r * 0.85f, g * 0.85f, b * 0.85f, a,  0f, vTiles,
             w, -h, -d,  1f, 0f, 0f,  r * 0.85f, g * 0.85f, b * 0.85f, a,  uTiles, vTiles,
             w,  h, -d,  1f, 0f, 0f,  r * 0.85f, g * 0.85f, b * 0.85f, a,  uTiles, 0f,
             w,  h,  d,  1f, 0f, 0f,  r * 0.85f, g * 0.85f, b * 0.85f, a,  0f, 0f
        )

        val indices = shortArrayOf(
            0, 1, 2,  0, 2, 3,    // Front
            4, 5, 6,  4, 6, 7,    // Back
            8, 9, 10, 8, 10, 11,  // Top
            12, 13, 14, 12, 14, 15, // Bottom
            16, 17, 18, 16, 18, 19, // Left
            20, 21, 22, 20, 22, 23  // Right
        )

        return createMesh(vertices, indices)
    }

    /**
     * Athletic V-Tapered Human Torso with sculpted shoulders and waist
     */
    fun createAnatomicalTorso(
        shoulderWidth: Float, waistWidth: Float, height: Float,
        chestDepth: Float, waistDepth: Float,
        r: Float, g: Float, b: Float, a: Float
    ): GLMesh {
        val sw = shoulderWidth / 2f
        val ww = waistWidth / 2f
        val cd = chestDepth / 2f
        val wd = waistDepth / 2f
        val h = height / 2f

        val vertices = floatArrayOf(
            // Back (-Z face, viewed by chase camera): 4 vertices
             sw,  h, -cd,  0f, 0f, -1f,  r, g, b, a,  0f, 0f,
            -sw,  h, -cd,  0f, 0f, -1f,  r, g, b, a,  1f, 0f,
            -ww, -h, -wd,  0f, 0f, -1f,  r, g, b, a,  1f, 1f,
             ww, -h, -wd,  0f, 0f, -1f,  r, g, b, a,  0f, 1f,

            // Front (+Z face): 4 vertices
            -sw,  h,  cd,  0f, 0f, 1f,  r, g, b, a,  0f, 0f,
             sw,  h,  cd,  0f, 0f, 1f,  r, g, b, a,  1f, 0f,
             ww, -h,  wd,  0f, 0f, 1f,  r, g, b, a,  1f, 1f,
            -ww, -h,  wd,  0f, 0f, 1f,  r, g, b, a,  0f, 1f,

            // Left (-X face): 4 vertices
            -sw,  h, -cd, -1f, 0f, 0f,  r * 0.85f, g * 0.85f, b * 0.85f, a,  0f, 0f,
            -sw,  h,  cd, -1f, 0f, 0f,  r * 0.85f, g * 0.85f, b * 0.85f, a,  1f, 0f,
            -ww, -h,  wd, -1f, 0f, 0f,  r * 0.85f, g * 0.85f, b * 0.85f, a,  1f, 1f,
            -ww, -h, -wd, -1f, 0f, 0f,  r * 0.85f, g * 0.85f, b * 0.85f, a,  0f, 1f,

            // Right (+X face): 4 vertices
             sw,  h,  cd,  1f, 0f, 0f,  r * 0.85f, g * 0.85f, b * 0.85f, a,  0f, 0f,
             sw,  h, -cd,  1f, 0f, 0f,  r * 0.85f, g * 0.85f, b * 0.85f, a,  1f, 0f,
             ww, -h, -wd,  1f, 0f, 0f,  r * 0.85f, g * 0.85f, b * 0.85f, a,  1f, 1f,
             ww, -h,  wd,  1f, 0f, 0f,  r * 0.85f, g * 0.85f, b * 0.85f, a,  0f, 1f,

            // Top (+Y neck/shoulders): 4 vertices
            -sw,  h,  cd,  0f, 1f, 0f,  r * 1.1f, g * 1.1f, b * 1.1f, a,  0f, 0f,
             sw,  h,  cd,  0f, 1f, 0f,  r * 1.1f, g * 1.1f, b * 1.1f, a,  1f, 0f,
             sw,  h, -cd,  0f, 1f, 0f,  r * 1.1f, g * 1.1f, b * 1.1f, a,  1f, 1f,
            -sw,  h, -cd,  0f, 1f, 0f,  r * 1.1f, g * 1.1f, b * 1.1f, a,  0f, 1f,

            // Bottom (-Y waist): 4 vertices
            -ww, -h, -wd,  0f, -1f, 0f, r * 0.7f, g * 0.7f, b * 0.7f, a,  0f, 0f,
             ww, -h, -wd,  0f, -1f, 0f, r * 0.7f, g * 0.7f, b * 0.7f, a,  1f, 0f,
             ww, -h,  wd,  0f, -1f, 0f, r * 0.7f, g * 0.7f, b * 0.7f, a,  1f, 1f,
            -ww, -h,  wd,  0f, -1f, 0f, r * 0.7f, g * 0.7f, b * 0.7f, a,  0f, 1f
        )

        val indices = shortArrayOf(
            0, 1, 2,  0, 2, 3,    // Back
            4, 5, 6,  4, 6, 7,    // Front
            8, 9, 10, 8, 10, 11,  // Left
            12, 13, 14, 12, 14, 15, // Right
            16, 17, 18, 16, 18, 19, // Top
            20, 21, 22, 20, 22, 23  // Bottom
        )

        return createMesh(vertices, indices)
    }

    fun createBillboardQuad(width: Float, height: Float): GLMesh {
        val w = width / 2f
        val h = height / 2f

        val vertices = floatArrayOf(
            -w, -h, 0f,  0f, 0f, -1f,  1f, 1f, 1f, 1f,  0f, 1f,
             w, -h, 0f,  0f, 0f, -1f,  1f, 1f, 1f, 1f,  1f, 1f,
             w,  h, 0f,  0f, 0f, -1f,  1f, 1f, 1f, 1f,  1f, 0f,
            -w,  h, 0f,  0f, 0f, -1f,  1f, 1f, 1f, 1f,  0f, 0f
        )
        val indices = shortArrayOf(2, 1, 0, 3, 2, 0)
        return createMesh(vertices, indices)
    }

    /**
     * Anatomical Cylinder / Ellipsoid Tube with Smooth Shading and Solid End Caps
     */
    fun createCappedCylinder(
        topRadiusX: Float, topRadiusZ: Float,
        bottomRadiusX: Float, bottomRadiusZ: Float,
        height: Float, segments: Int,
        r: Float, g: Float, b: Float, a: Float,
        withTopCap: Boolean = true,
        withBottomCap: Boolean = true
    ): GLMesh {
        val h = height / 2f
        val vertexList = mutableListOf<Float>()
        val indexList = mutableListOf<Short>()

        // 1. Side Vertices with Smooth Normals
        for (i in 0..segments) {
            val angle = (i.toFloat() / segments) * 2f * Math.PI.toFloat()
            val cosA = cos(angle)
            val sinA = sin(angle)
            val u = i.toFloat() / segments

            val xBottom = cosA * bottomRadiusX
            val zBottom = sinA * bottomRadiusZ
            val xTop = cosA * topRadiusX
            val zTop = sinA * topRadiusZ

            val nx = cosA
            val nz = sinA
            val ny = ((bottomRadiusX + bottomRadiusZ) - (topRadiusX + topRadiusZ)) / (2f * max(0.01f, height))
            val len = sqrt(nx * nx + ny * ny + nz * nz)

            // Bottom vertex (v = 1f)
            vertexList.addAll(listOf(xBottom, -h, zBottom, nx / len, ny / len, nz / len, r, g, b, a, u, 1f))
            // Top vertex (v = 0f)
            vertexList.addAll(listOf(xTop, h, zTop, nx / len, ny / len, nz / len, r * 1.08f, g * 1.08f, b * 1.08f, a, u, 0f))
        }

        // Side Indices
        for (i in 0 until segments) {
            val idx = (i * 2).toShort()
            val nextIdx = ((i + 1) * 2).toShort()
            indexList.addAll(listOf(idx, (idx + 1).toShort(), nextIdx))
            indexList.addAll(listOf(nextIdx, (idx + 1).toShort(), (nextIdx + 1).toShort()))
        }

        // 2. Top Cap (+Y)
        if (withTopCap) {
            val topCenterIdx = (vertexList.size / 12).toShort()
            vertexList.addAll(listOf(0f, h, 0f, 0f, 1f, 0f, r * 1.15f, g * 1.15f, b * 1.15f, a, 0.5f, 0.5f))

            val perimeterStart = (vertexList.size / 12).toShort()
            for (i in 0..segments) {
                val angle = (i.toFloat() / segments) * 2f * Math.PI.toFloat()
                val cosA = cos(angle)
                val sinA = sin(angle)
                val x = cosA * topRadiusX
                val z = sinA * topRadiusZ
                val u = 0.5f + cosA * 0.5f
                val v = 0.5f + sinA * 0.5f
                vertexList.addAll(listOf(x, h, z, 0f, 1f, 0f, r * 1.12f, g * 1.12f, b * 1.12f, a, u, v))
            }

            for (i in 0 until segments) {
                val p1 = (perimeterStart + i).toShort()
                val p2 = (perimeterStart + i + 1).toShort()
                indexList.addAll(listOf(topCenterIdx, p2, p1))
            }
        }

        // 3. Bottom Cap (-Y)
        if (withBottomCap) {
            val botCenterIdx = (vertexList.size / 12).toShort()
            vertexList.addAll(listOf(0f, -h, 0f, 0f, -1f, 0f, r * 0.75f, g * 0.75f, b * 0.75f, a, 0.5f, 0.5f))

            val perimeterStart = (vertexList.size / 12).toShort()
            for (i in 0..segments) {
                val angle = (i.toFloat() / segments) * 2f * Math.PI.toFloat()
                val cosA = cos(angle)
                val sinA = sin(angle)
                val x = cosA * bottomRadiusX
                val z = sinA * bottomRadiusZ
                val u = 0.5f + cosA * 0.5f
                val v = 0.5f + sinA * 0.5f
                vertexList.addAll(listOf(x, -h, z, 0f, -1f, 0f, r * 0.75f, g * 0.75f, b * 0.75f, a, u, v))
            }

            for (i in 0 until segments) {
                val p1 = (perimeterStart + i).toShort()
                val p2 = (perimeterStart + i + 1).toShort()
                indexList.addAll(listOf(botCenterIdx, p1, p2))
            }
        }

        return createMesh(vertexList.toFloatArray(), indexList.toShortArray())
    }

    /**
     * Tapered Anatomical Cylinder with Smooth Shading and Solid Caps
     */
    fun createTaperedLimb(
        topRadius: Float, bottomRadius: Float, height: Float,
        segments: Int, r: Float, g: Float, b: Float, a: Float,
        withCaps: Boolean = true
    ): GLMesh {
        return createCappedCylinder(
            topRadius, topRadius, bottomRadius, bottomRadius,
            height, segments, r, g, b, a,
            withTopCap = withCaps, withBottomCap = withCaps
        )
    }

    /** One buffered mesh per crown, with folded blades and tapered leaflets. */
    fun createFronds(): GLMesh {
        val vertices = mutableListOf<Float>()
        val indices = mutableListOf<Short>()
        for (branch in 0 until 10) {
            val angle = branch * 2.39996f
            val dx = cos(angle)
            val dz = sin(angle)
            val length = .86f + .16f*(branch%3)
            fun point(u: Float, across: Float, droop: Float): Short {
                val forward = u*length
                val height = .64f*sin(u*2.8f) - .23f*u - droop
                val idx = (vertices.size / 12).toShort()
                val sun = .84f + .14f*cos(angle) + .10f*u
                vertices.addAll(listOf(dx*forward-dz*across,height,dz*forward+dx*across,
                    .2f*dx,1f,.2f*dz,.19f*sun,.47f*sun,.29f*sun,1f,0f,0f))
                return idx
            }
            fun blade(a: Short,b: Short,c: Short) {
                indices.addAll(listOf(a,b,c,c,b,a))
            }
            for (n in 0 until 7) {
                val u = n/7f
                val next = (n+1)/7f
                val l = point(u,-.016f,0f)
                val r = point(u,.016f,0f)
                val l2 = point(next,-.014f,0f)
                val r2 = point(next,.014f,0f)
                blade(l,l2,r)
                blade(r,l2,r2)
                val spread = .055f+.23f*sin((u+.05f)*3.14f)
                for (side in -1..1 step 2)
                    blade(point(u,0f,0f),point(next,0f,0f),point(next+.06f,side*spread,.095f))
            }
        }
        return createMesh(vertices.toFloatArray(),indices.toShortArray())
    }

    fun createCanopy(): GLMesh {
        val vertices = mutableListOf<Float>()
        val indices = mutableListOf<Short>()
        val radii = floatArrayOf(.5f, 3.4f, 4.4f, 3.0f, .18f)
        val heights = floatArrayOf(-.9f, -.15f, 1.15f, 2.5f, 3.2f)
        val segments = 12
        for (ring in radii.indices) {
            for (i in 0 until segments) {
                val angle = i * 2f * Math.PI.toFloat() / segments
                val nx = cos(angle)
                val nz = sin(angle)
                val radius = radii[ring] * (1f + .12f * sin(3f*angle + .65f*ring))
                val shade = .88f + .12f*sin(angle*5f + ring)
                vertices.addAll(listOf(radius*nx, heights[ring], radius*nz,
                    nx,(ring-1.4f)*.7f,nz, .16f*shade,.41f*shade,.25f*shade,1f,0f,0f))
                if (ring < radii.lastIndex) {
                    val a = ring*segments+i
                    val b = ring*segments+(i+1)%segments
                    indices.addAll(listOf(a.toShort(),(a+segments).toShort(),b.toShort(),
                        b.toShort(),(a+segments).toShort(),(b+segments).toShort()))
                }
            }
        }
        return createMesh(vertices.toFloatArray(),indices.toShortArray())
    }

    fun createCone(radius: Float, height: Float, segments: Int, r: Float, g: Float, b: Float, a: Float): GLMesh {
        val vertexList = mutableListOf<Float>()
        val indexList = mutableListOf<Short>()

        // Apex vertex
        vertexList.addAll(listOf(0f, height, 0f, 0f, 1f, 0f, r * 1.2f, g * 1.2f, b * 1.2f, a, 0.5f, 0f))

        // Base perimeter vertices
        for (i in 0..segments) {
            val angle = (i.toFloat() / segments) * 2f * Math.PI.toFloat()
            val cosA = cos(angle)
            val sinA = sin(angle)
            val u = i.toFloat() / segments
            vertexList.addAll(listOf(cosA * radius, 0f, sinA * radius, cosA, 0.4f, sinA, r, g, b, a, u, 1f))
        }

        for (i in 1..segments) {
            indexList.addAll(listOf(0.toShort(), (i + 1).toShort(), i.toShort()))
        }

        return createMesh(vertexList.toFloatArray(), indexList.toShortArray())
    }

    fun createPyramidTier(baseWidth: Float, height: Float, r: Float, g: Float, b: Float, a: Float): GLMesh {
        val w1 = baseWidth / 2f
        val w2 = baseWidth * 0.35f
        val h = height

        val vertices = floatArrayOf(
            // Bottom face
            -w1, 0f, -w1,  0f, -1f, 0f,  r, g, b, a,  0f, 1f,
             w1, 0f, -w1,  0f, -1f, 0f,  r, g, b, a,  1f, 1f,
             w1, 0f,  w1,  0f, -1f, 0f,  r, g, b, a,  1f, 0f,
            -w1, 0f,  w1,  0f, -1f, 0f,  r, g, b, a,  0f, 0f,

            // Top plateau
            -w2, h, -w2,  0f, 1f, 0f,  r * 1.2f, g * 1.2f, b * 1.2f, a,  0f, 1f,
             w2, h, -w2,  0f, 1f, 0f,  r * 1.2f, g * 1.2f, b * 1.2f, a,  1f, 1f,
             w2, h,  w2,  0f, 1f, 0f,  r * 1.2f, g * 1.2f, b * 1.2f, a,  1f, 0f,
            -w2, h,  w2,  0f, 1f, 0f,  r * 1.2f, g * 1.2f, b * 1.2f, a,  0f, 0f
        )

        val indices = shortArrayOf(
            // Bottom
            0, 1, 2,  0, 2, 3,
            // Top
            4, 5, 6,  4, 6, 7,
            // Sloped Sides
            0, 4, 5,  0, 5, 1, // Back
            1, 5, 6,  1, 6, 2, // Right
            2, 6, 7,  2, 7, 3, // Front
            3, 7, 4,  3, 4, 0  // Left
        )

        return createMesh(vertices, indices)
    }

    private fun createMesh(vertices: FloatArray, indices: ShortArray): GLMesh {
        val vBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(vertices)
        vBuffer.position(0)

        val iBuffer = ByteBuffer.allocateDirect(indices.size * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()
            .put(indices)
        iBuffer.position(0)

        return GLMesh(vBuffer, iBuffer, indices.size)
    }
}
