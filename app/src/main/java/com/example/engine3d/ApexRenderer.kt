package com.example.engine3d

import android.content.res.AssetManager
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.data.CarBodyStyle
import com.example.data.GameCatalog
import com.example.data.RacePhase
import com.example.data.TrackTheme
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class ApexRenderer(
    initialEngine: RaceEngine,
    private val assets: AssetManager,
    @Volatile private var onHudUpdate: (com.example.data.HudSnapshot) -> Unit
) : GLSurfaceView.Renderer {
    private var engine: RaceEngine = initialEngine
    @Volatile private var pendingEngine: RaceEngine? = null

    fun bindEngine(newEngine: RaceEngine, hudListener: (com.example.data.HudSnapshot) -> Unit) {
        onHudUpdate = hudListener
        pendingEngine = newEngine
    }

    private lateinit var litShader: LitShaderProgram
    private lateinit var unlitShader: UnlitShaderProgram

    private val carMeshes = mutableMapOf<CarBodyStyle, CarMeshBundle>()
    private val realCarModels = mutableMapOf<String, RealCarModel?>()
    private lateinit var aeroDetailsMesh: GpuMesh
    private lateinit var caliperMesh: GpuMesh
    private lateinit var underglowMesh: GpuMesh
    private lateinit var spoilerMeshes: Map<String, GpuMesh>
    private lateinit var liveryMeshes: Map<String, GpuMesh>
    private lateinit var bodyKitMeshes: Map<String, GpuMesh>
    private lateinit var hoodMeshes: Map<String, GpuMesh>
    private lateinit var exhaustMeshes: Map<String, GpuMesh>
    private lateinit var roofMeshes: Map<String, GpuMesh>
    private lateinit var wheelStyleRimMeshes: Map<String, GpuMesh>

    private lateinit var spectatorMesh: SpectatorMeshBundle
    private lateinit var balloonMesh: GpuMesh
    private lateinit var coinMesh: GpuMesh
    private lateinit var flameMesh: GpuMesh
    private lateinit var shadowMesh: GpuMesh
    private lateinit var unitQuadMesh: GpuMesh
    private lateinit var particleBoxMesh: GpuMesh
    private lateinit var lightOrbMesh: GpuMesh

    private var asphaltTex = 0
    private var terrainTex = 0
    private var checkeredTex = 0
    private var boostPadTex = 0
    private var shadowTex = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val normalMatrix = FloatArray(9)
    private val wheelMatrix = FloatArray(16)

    private var camX = 0f; private var camY = 6f; private var camZ = 18f
    private var lookX = 0f; private var lookY = 1.5f; private var lookZ = 0f
    private var currentFov = 58f
    private var aspectRatio = 16f / 9f
    private var camInitialized = false
    private var lastFrameNs = 0L
    private var hudAccumSecCheck = 0f

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        litShader = LitShaderProgram()
        unlitShader = UnlitShaderProgram()

        carMeshes.clear()
        realCarModels.clear()
        val initialModelFile = AssetCarModelLoader.modelFileForCar(engine.playerCar.id, engine.playerCar.style)
        realCarModels[initialModelFile] = AssetCarModelLoader.load(assets, initialModelFile)
        carMeshes[engine.playerCar.style] = CarMeshFactory.buildCar(engine.playerCar.style)
        aeroDetailsMesh = CarMeshExtras.buildAeroDetails()
        caliperMesh = CarMeshExtras.buildBrakeCaliper()
        underglowMesh = CarMeshExtras.buildUnderglowQuad()
        spoilerMeshes = CarMeshExtras.buildSpoilerMap()
        liveryMeshes = CarMeshExtras.buildLiveryMap()
        bodyKitMeshes = CarMeshExtras.buildBodyKitMap()
        hoodMeshes = CarMeshExtras.buildHoodMap()
        exhaustMeshes = CarMeshExtras.buildExhaustMap()
        roofMeshes = CarMeshExtras.buildRoofMap()
        wheelStyleRimMeshes = CarMeshExtras.buildWheelStyleRimMap()

        spectatorMesh = CarMeshFactory.buildSpectatorMesh()
        balloonMesh = CarMeshFactory.buildBalloonMesh()
        coinMesh = CarMeshFactory.buildCoinMesh()
        flameMesh = CarMeshFactory.buildFlameCone()
        shadowMesh = CarMeshFactory.buildShadowQuad()
        unitQuadMesh = CarMeshFactory.buildUnitQuadY()
        particleBoxMesh = MeshBuilder().apply { box(0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f) }.build()
        lightOrbMesh = MeshBuilder().apply { cylinderY(0f, -0.45f, 0f, 0.9f, 0.55f, 0.55f, 10, 1f, 1f, 1f) }.build()

        asphaltTex = ProceduralTextures.createAsphaltTexture()
        terrainTex = ProceduralTextures.createTerrainTexture()
        checkeredTex = ProceduralTextures.createCheckeredTexture()
        boostPadTex = ProceduralTextures.createBoostPadTexture()
        shadowTex = ProceduralTextures.createShadowTexture()

        lastFrameNs = System.nanoTime()
        camInitialized = false
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        aspectRatio = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, currentFov, aspectRatio, 0.4f, 950f)
    }

    override fun onDrawFrame(gl: GL10?) {
        pendingEngine?.let { next ->
            if (next !== engine) { engine = next; camInitialized = false }
            pendingEngine = null
        }
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
        lastFrameNs = now

        val frameWorld: TrackWorld
        val frameCity: CityFreeRoamWorld?
        val frameRacers: List<RacerState>
        val hudSnap: com.example.data.HudSnapshot?
        synchronized(engine) {
            engine.step(dt)
            frameWorld = engine.world
            frameCity = if (engine.phase == RacePhase.FREE_ROAM) engine.cityWorld else null
            frameRacers = engine.racers.map { it.copy(worldPos = it.worldPos, forward = it.forward, right = it.right, up = it.up) }
            hudAccumSecCheck += dt
            if (hudAccumSecCheck >= 0.05f) { hudAccumSecCheck = 0f; hudSnap = engine.lastHudSnapshot } else hudSnap = null
        }

        if (frameCity != null) renderCityFreeRoam(dt, frameCity, frameRacers)
        else renderTrackScene(dt, frameWorld, frameRacers)

        if (hudSnap != null) onHudUpdate(hudSnap)
    }

    private fun renderCityFreeRoam(dt: Float, city: CityFreeRoamWorld, racers: List<RacerState>) {
        GLES20.glClearColor(0.58f, 0.80f, 0.96f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        updateCamera(dt, racers)
        Matrix.perspectiveM(projMatrix, 0, currentFov, aspectRatio, 0.4f, 980f)
        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES20.glDepthMask(false)
        unlitShader.use()
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, camX, camY - 25f, camZ)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(unlitShader.uColor, 1f, 1f, 1f, 1f)
        GLES20.glUniform1f(unlitShader.uUseTexture, 0f)
        city.skyDomeMesh.drawUnlit(unlitShader)
        GLES20.glDepthMask(true)

        litShader.use()
        GLES20.glUniform3f(litShader.uCameraPos, camX, camY, camZ)
        GLES20.glUniform3f(litShader.uSunDir, 0.45f, 0.82f, 0.35f)
        GLES20.glUniform3f(litShader.uSunColor, 1f, 0.96f, 0.88f)
        GLES20.glUniform3f(litShader.uAmbientSky, 0.56f, 0.72f, 0.92f)
        GLES20.glUniform3f(litShader.uAmbientGround, 0.30f, 0.34f, 0.28f)
        GLES20.glUniform3f(litShader.uFogColor, 0.62f, 0.82f, 0.97f)
        GLES20.glUniform1f(litShader.uFogStart, 180f)
        GLES20.glUniform1f(litShader.uFogEnd, 520f)
        GLES20.glUniform3f(litShader.uEmissive, 0f, 0f, 0f)
        Matrix.setIdentityM(modelMatrix, 0)
        setModelUniforms(modelMatrix)
        GLES20.glUniform4f(litShader.uColorTint, 1f, 1f, 1f, 1f)
        GLES20.glUniform1f(litShader.uUseTexture, 0f)
        GLES20.glUniform1f(litShader.uSpecularStrength, 0.12f)
        GLES20.glUniform1f(litShader.uShininess, 10f)
        city.groundMesh.drawLit(litShader)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, asphaltTex)
        GLES20.glUniform1i(litShader.uTex, 0)
        GLES20.glUniform1f(litShader.uUseTexture, 1f)
        city.roadMesh.drawLit(litShader)
        GLES20.glUniform1f(litShader.uUseTexture, 0f)
        city.propsMesh.drawLit(litShader)

        unlitShader.use()
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(unlitShader.uColor, 1f, 1f, 1f, 1f)
        GLES20.glUniform1f(unlitShader.uUseTexture, 0f)
        city.emissiveMesh.drawUnlit(unlitShader)

        // Glowing city beacons
        for (b in city.beacons) {
            if (b.collected) continue
            val pulse = 0.85f + sin(engine.elapsedTimeSec * 4.5f + b.id) * 0.2f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, b.x, 3.5f + sin(engine.elapsedTimeSec * 3f + b.id) * 0.5f, b.z)
            Matrix.scaleM(modelMatrix, 0, 1.4f * pulse, 7.0f, 1.4f * pulse)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(unlitShader.uColor, 0.0f, 0.94f, 1.0f, 0.62f)
            lightOrbMesh.drawUnlit(unlitShader)
        }

        drawSkidMarks()
        for (r in racers) drawCarShadow(r)
        for (r in racers) drawCar(r)
        drawParticles()
        racers.firstOrNull { it.isPlayer }?.let { drawSpeedStreaks3D(it) }
    }

    private fun renderTrackScene(dt: Float, world: TrackWorld, racers: List<RacerState>) {
        val spec = world.spec
        GLES20.glClearColor(spec.fogColor[0], spec.fogColor[1], spec.fogColor[2], 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        updateCamera(dt, racers)

        Matrix.perspectiveM(projMatrix, 0, currentFov, aspectRatio, 0.4f, 1250f)
        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES20.glDepthMask(false)
        unlitShader.use()
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, camX, camY - 25f, camZ)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(unlitShader.uColor, 1f, 1f, 1f, 1f)
        GLES20.glUniform1f(unlitShader.uUseTexture, 0f)
        world.skyDomeMesh.drawUnlit(unlitShader)
        GLES20.glDepthMask(true)

        litShader.use()
        GLES20.glUniform3f(litShader.uCameraPos, camX, camY, camZ)
        GLES20.glUniform3fv(litShader.uSunDir, 1, spec.sunDir, 0)
        GLES20.glUniform3fv(litShader.uSunColor, 1, spec.sunColor, 0)
        GLES20.glUniform3fv(litShader.uAmbientSky, 1, spec.ambientSky, 0)
        GLES20.glUniform3fv(litShader.uAmbientGround, 1, spec.ambientGround, 0)
        GLES20.glUniform3fv(litShader.uFogColor, 1, spec.fogColor, 0)
        GLES20.glUniform1f(litShader.uFogStart, spec.fogStart)
        GLES20.glUniform1f(litShader.uFogEnd, spec.fogEnd)
        GLES20.glUniform3f(litShader.uEmissive, 0f, 0f, 0f)
        Matrix.setIdentityM(modelMatrix, 0)
        setModelUniforms(modelMatrix)

        // Procedural textured terrain
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, terrainTex)
        GLES20.glUniform1i(litShader.uTex, 0)
        GLES20.glUniform1f(litShader.uUseTexture, 1f)
        GLES20.glUniform4f(litShader.uColorTint, 1f, 1f, 1f, 1f)
        GLES20.glUniform1f(litShader.uSpecularStrength, 0.08f)
        GLES20.glUniform1f(litShader.uShininess, 8f)
        world.terrainMesh.drawLit(litShader)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, asphaltTex)
        GLES20.glUniform1f(litShader.uSpecularStrength, 0.24f)
        GLES20.glUniform1f(litShader.uShininess, 26f)
        world.roadMesh.drawLit(litShader)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, checkeredTex)
        world.startLineMesh.drawLit(litShader)

        GLES20.glUniform1f(litShader.uUseTexture, 0f)
        GLES20.glUniform1f(litShader.uSpecularStrength, 0.14f)
        GLES20.glUniform1f(litShader.uShininess, 14f)
        world.curbsMesh.drawLit(litShader)
        world.railsMesh.drawLit(litShader)
        world.propsMesh.drawLit(litShader)

        // Cheering 3D spectator NPCs & floating sky balloons
        drawSpectators(world, racers.firstOrNull { it.isPlayer })
        drawBalloons(world)

        unlitShader.use()
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(unlitShader.uColor, 1f, 1f, 1f, 1f)
        GLES20.glUniform1f(unlitShader.uUseTexture, 0f)
        world.emissivePropsMesh.drawUnlit(unlitShader)
        drawTrafficLights(world)

        // Boost pads
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, boostPadTex)
        GLES20.glUniform1i(unlitShader.uTex, 0)
        GLES20.glUniform1f(unlitShader.uUseTexture, 1f)
        val padPulse = 0.85f + sin(engine.elapsedTimeSec * 8f) * 0.15f
        GLES20.glUniform4f(unlitShader.uColor, padPulse, 1f, 1f, 0.94f)
        for (pad in world.boostPads) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, pad.pos.x, pad.pos.y + 0.05f, pad.pos.z)
            val yaw = Math.toDegrees(kotlin.math.atan2(-pad.sample.forward.x, -pad.sample.forward.z).toDouble()).toFloat()
            Matrix.rotateM(modelMatrix, 0, yaw, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, 4.4f, 1f, 8.2f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
            unitQuadMesh.drawUnlit(unlitShader)
        }

        drawSkidMarks()
        for (r in racers) {
            if ((engine.phase == RacePhase.MENU_ORBIT || engine.phase == RacePhase.GARAGE_ORBIT) && !r.isPlayer) continue
            drawCarShadow(r)
        }

        litShader.use()
        GLES20.glUniform1f(litShader.uUseTexture, 0f)
        GLES20.glUniform1f(litShader.uSpecularStrength, 0.95f)
        GLES20.glUniform1f(litShader.uShininess, 42f)
        GLES20.glUniform3f(litShader.uEmissive, 0.35f, 0.25f, 0.04f)
        GLES20.glUniform4f(litShader.uColorTint, 1f, 1f, 1f, 1f)
        for (c in world.coins) {
            if (c.collected) continue
            val bob = sin(engine.elapsedTimeSec * 4.5f + c.dist * 0.1f) * 0.22f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, c.pos.x, c.pos.y + bob, c.pos.z)
            Matrix.rotateM(modelMatrix, 0, engine.coinSpinAngle + c.dist * 4f, 0f, 1f, 0f)
            setModelUniforms(modelMatrix)
            coinMesh.drawLit(litShader)
        }
        GLES20.glUniform3f(litShader.uEmissive, 0f, 0f, 0f)

        for (r in racers) {
            if ((engine.phase == RacePhase.MENU_ORBIT || engine.phase == RacePhase.GARAGE_ORBIT) && !r.isPlayer) continue
            drawCar(r)
        }

        drawAmbientWeather(spec.theme)
        drawParticles()
        racers.firstOrNull { it.isPlayer }?.let { drawSpeedStreaks3D(it) }
    }

    private fun drawSpectators(world: TrackWorld, player: RacerState?) {
        val t = engine.elapsedTimeSec
        val excite = if (engine.phase == RacePhase.FINISHED) 1.5f else 1.0f
        for (sp in world.spectators) {
            val distSq = if (player != null) {
                val dx = sp.pos.x - player.worldPos.x; val dz = sp.pos.z - player.worldPos.z
                dx * dx + dz * dz
            } else 999f
            val nearBoost = if (distSq < 900f) 1.6f else 1.0f
            val jump = abs(sin(t * 4.2f * excite + sp.phaseOffset)) * 0.28f * nearBoost
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, sp.pos.x, sp.pos.y + jump, sp.pos.z)
            Matrix.rotateM(modelMatrix, 0, sp.yawDeg, 0f, 1f, 0f)
            setModelUniforms(modelMatrix)
            GLES20.glUniform4f(litShader.uColorTint, sp.shirtR, sp.shirtG, sp.shirtB, 1f)
            spectatorMesh.torsoMesh.drawLit(litShader)
            GLES20.glUniform4f(litShader.uColorTint, 1f, 1f, 1f, 1f)
            spectatorMesh.limbsMesh.drawLit(litShader)
            if (sp.hasFlag) {
                Matrix.rotateM(modelMatrix, 0, sin(t * 6.5f + sp.phaseOffset) * 18f, 0f, 0f, 1f)
                setModelUniforms(modelMatrix)
                GLES20.glUniform4f(litShader.uColorTint, sp.flagR, sp.flagG, sp.flagB, 1f)
                spectatorMesh.flagMesh.drawLit(litShader)
            }
        }
    }

    private fun drawBalloons(world: TrackWorld) {
        val t = engine.elapsedTimeSec
        for (bl in world.balloons) {
            val ang = t * bl.speed + bl.phase
            val bx = bl.center.x + cos(ang) * bl.radius
            val bz = bl.center.z + sin(ang) * bl.radius
            val by = bl.center.y + sin(t * 0.7f + bl.phase) * 3.5f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, bx, by, bz)
            setModelUniforms(modelMatrix)
            GLES20.glUniform4f(litShader.uColorTint, bl.r, bl.g, bl.b, 1f)
            balloonMesh.drawLit(litShader)
        }
    }

    private fun drawSkidMarks() {
        unlitShader.use()
        GLES20.glUniform1f(unlitShader.uUseTexture, 0f)
        GLES20.glDepthMask(false)
        for (s in engine.skidMarks) {
            if (!s.active) continue
            val alpha = (s.life / s.maxLife).coerceIn(0f, 1f) * 0.56f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, s.x, s.y, s.z)
            Matrix.rotateM(modelMatrix, 0, s.yawDeg, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, 0.34f, 1f, 1.05f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(unlitShader.uColor, 0.05f, 0.05f, 0.06f, alpha)
            unitQuadMesh.drawUnlit(unlitShader)
        }
        GLES20.glDepthMask(true)
    }

    private fun drawCarShadow(r: RacerState) {
        unlitShader.use()
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, shadowTex)
        GLES20.glUniform1i(unlitShader.uTex, 0)
        GLES20.glUniform1f(unlitShader.uUseTexture, 1f)
        GLES20.glUniform4f(unlitShader.uColor, 1f, 1f, 1f, 0.88f)
        GLES20.glDepthMask(false)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, r.worldPos.x, r.worldPos.y + 0.06f, r.worldPos.z)
        Matrix.rotateM(modelMatrix, 0, Math.toDegrees(r.yawRad.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
        shadowMesh.drawUnlit(unlitShader)
        GLES20.glDepthMask(true)
    }

    private fun drawTrafficLights(world: TrackWorld) {
        val cInt = engine.lastCountdownInt
        val phase = engine.phase
        world.lightPositions.forEachIndexed { idx, lp ->
            val (lr, lg, lb) = when {
                phase == RacePhase.RACING || (phase == RacePhase.COUNTDOWN && cInt == 0) -> Triple(0.10f, 1.0f, 0.45f)
                phase == RacePhase.COUNTDOWN && (3 - idx) >= cInt -> Triple(1.0f, 0.16f, 0.14f)
                else -> Triple(0.24f, 0.26f, 0.30f)
            }
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, lp.x, lp.y, lp.z)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(unlitShader.uColor, lr, lg, lb, 1f)
            lightOrbMesh.drawUnlit(unlitShader)
        }
    }

    private fun drawCar(r: RacerState) {
        val modelFile = AssetCarModelLoader.modelFileForCar(r.carId, r.carStyle)
        val realModel = realCarModels.getOrPut(modelFile) { AssetCarModelLoader.load(assets, modelFile) }
        val custom = if (r.isPlayer) engine.playerCustomization else com.example.data.CarCustomization()
        val finish = GameCatalog.finishById(custom.finishId)
        val rim = GameCatalog.rimById(custom.rimId)
        val underglow = GameCatalog.underglowById(custom.underglowId)
        val tint = GameCatalog.tintById(custom.tintId)
        val stance = GameCatalog.stanceById(custom.stanceId)
        val headlight = GameCatalog.headlightById(custom.headlightId)
        val flame = GameCatalog.nitroFlameById(custom.nitroFlameId)

        val yawDeg = Math.toDegrees(r.yawRad.toDouble()).toFloat()
        val rollDeg = Math.toDegrees(r.bodyRoll.toDouble()).toFloat()
        val pitchDeg = Math.toDegrees(r.bodyPitch.toDouble()).toFloat()

        // Underglow pad under player car
        if (r.isPlayer && underglow.id != "none") {
            unlitShader.use()
            GLES20.glUniform1f(unlitShader.uUseTexture, 0f)
            GLES20.glDepthMask(false)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, r.worldPos.x, r.worldPos.y + 0.08f, r.worldPos.z)
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(unlitShader.uColor, underglow.r, underglow.g, underglow.b, 0.55f)
            underglowMesh.drawUnlit(unlitShader)
            GLES20.glDepthMask(true)
        }

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, r.worldPos.x, r.worldPos.y + stance.value, r.worldPos.z)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, rollDeg, 0f, 0f, 1f)
        Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)

        val flameZ: Float
        if (realModel != null) {
            litShader.use()
            setModelUniforms(modelMatrix)
            GLES20.glUniform1f(litShader.uUseTexture, 0f)
            val ts = finish.tintScale
            GLES20.glUniform4f(litShader.uColorTint, (r.paintR * ts).coerceAtMost(1f), (r.paintG * ts).coerceAtMost(1f), (r.paintB * ts).coerceAtMost(1f), 1f)
            GLES20.glUniform1f(litShader.uSpecularStrength, finish.specStrength.coerceAtLeast(0.55f))
            GLES20.glUniform1f(litShader.uShininess, finish.shininess.coerceAtLeast(36f))
            GLES20.glUniform3f(litShader.uEmissive, 0f, 0f, 0f)
            realModel.bodyPaintMesh.drawLit(litShader)

            // Natural baked trim (tires, grilles, carbon, mirrors, chrome, badges)
            GLES20.glUniform4f(litShader.uColorTint, 1f, 1f, 1f, 1f)
            GLES20.glUniform1f(litShader.uSpecularStrength, 0.42f)
            GLES20.glUniform1f(litShader.uShininess, 26f)
            realModel.bodyTrimMesh.drawLit(litShader)

            // Wheel rims tinted by player rim color
            if (realModel.wheelRimMesh.vertexCount > 0) {
                GLES20.glUniform4f(litShader.uColorTint, rim.r, rim.g, rim.b, 1f)
                GLES20.glUniform1f(litShader.uSpecularStrength, 0.80f)
                GLES20.glUniform1f(litShader.uShininess, 56f)
                realModel.wheelRimMesh.drawLit(litShader)
            }

            // Tinted glossy windows
            if (realModel.glassMesh.vertexCount > 0) {
                GLES20.glUniform4f(litShader.uColorTint, tint.r, tint.g, tint.b, 1f)
                GLES20.glUniform1f(litShader.uSpecularStrength, 0.95f)
                GLES20.glUniform1f(litShader.uShininess, 72f)
                realModel.glassMesh.drawLit(litShader)
            }

            // Unlit headlights & glowing brake/tail lights
            unlitShader.use()
            GLES20.glUniform1f(unlitShader.uUseTexture, 0f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
            if (realModel.headlightsMesh.vertexCount > 0) {
                GLES20.glUniform4f(unlitShader.uColor, headlight.r, headlight.g, headlight.b, 1f)
                realModel.headlightsMesh.drawUnlit(unlitShader)
            }
            if (realModel.brakeLightsMesh.vertexCount > 0) {
                val brakeBright = if (r.braking || r.drifting) 1.0f else 0.52f
                GLES20.glUniform4f(unlitShader.uColor, brakeBright, 0.10f * brakeBright, 0.14f * brakeBright, 1f)
                realModel.brakeLightsMesh.drawUnlit(unlitShader)
            }
            flameZ = realModel.rearZ + 0.08f
        } else {
            // Fallback procedural car if asset failed to load
            val bundle = carMeshes.getOrPut(r.carStyle) { CarMeshFactory.buildCar(r.carStyle) }
            val caliper = GameCatalog.caliperById(custom.caliperId)
            val camberDeg = GameCatalog.camberById(custom.camberId).value

            litShader.use()
            setModelUniforms(modelMatrix)
            GLES20.glUniform1f(litShader.uUseTexture, 0f)
            val ts = finish.tintScale
            GLES20.glUniform4f(litShader.uColorTint, (r.paintR * ts).coerceAtMost(1f), (r.paintG * ts).coerceAtMost(1f), (r.paintB * ts).coerceAtMost(1f), 1f)
            GLES20.glUniform1f(litShader.uSpecularStrength, finish.specStrength)
            GLES20.glUniform1f(litShader.uShininess, finish.shininess)
            GLES20.glUniform3f(litShader.uEmissive, 0f, 0f, 0f)
            bundle.bodyPaintMesh.drawLit(litShader)

            GLES20.glUniform4f(litShader.uColorTint, 1f, 1f, 1f, 1f)
            GLES20.glUniform1f(litShader.uSpecularStrength, 0.45f)
            GLES20.glUniform1f(litShader.uShininess, 28f)
            bundle.bodyTrimMesh.drawLit(litShader)
            aeroDetailsMesh.drawLit(litShader)

            GLES20.glUniform4f(litShader.uColorTint, tint.r, tint.g, tint.b, 1f)
            GLES20.glUniform1f(litShader.uSpecularStrength, 0.90f)
            GLES20.glUniform1f(litShader.uShininess, 64f)
            bundle.glassMesh.drawLit(litShader)

            if (r.isPlayer) {
                GLES20.glUniform4f(litShader.uColorTint, 1f, 1f, 1f, 1f)
                spoilerMeshes[custom.spoilerId]?.drawLit(litShader)
                liveryMeshes[custom.liveryId]?.drawLit(litShader)
                bodyKitMeshes[custom.bodyKitId]?.drawLit(litShader)
                hoodMeshes[custom.hoodId]?.drawLit(litShader)
                exhaustMeshes[custom.exhaustId]?.drawLit(litShader)
                roofMeshes[custom.roofId]?.drawLit(litShader)
            }

            val steerDeg = Math.toDegrees(r.steerVisual.toDouble()).toFloat()
            val spinDeg = Math.toDegrees(r.wheelSpin.toDouble()).toFloat()
            val customRimMesh = if (r.isPlayer) wheelStyleRimMeshes[custom.wheelStyleId] ?: bundle.wheelRimMesh else bundle.wheelRimMesh
            bundle.wheelOffsets.forEachIndexed { idx, offset ->
                val sideSign = if (idx % 2 == 0) 1f else -1f
                Matrix.setIdentityM(wheelMatrix, 0)
                Matrix.translateM(wheelMatrix, 0, r.worldPos.x, r.worldPos.y, r.worldPos.z)
                Matrix.rotateM(wheelMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.translateM(wheelMatrix, 0, offset.x, offset.y, offset.z)
                if (idx < 2) Matrix.rotateM(wheelMatrix, 0, -steerDeg, 0f, 1f, 0f)
                Matrix.rotateM(wheelMatrix, 0, sideSign * camberDeg, 0f, 0f, 1f)
                setModelUniforms(wheelMatrix)
                GLES20.glUniform4f(litShader.uColorTint, caliper.r, caliper.g, caliper.b, 1f)
                caliperMesh.drawLit(litShader)
                Matrix.rotateM(wheelMatrix, 0, -spinDeg, 1f, 0f, 0f)
                setModelUniforms(wheelMatrix)
                GLES20.glUniform4f(litShader.uColorTint, 1f, 1f, 1f, 1f)
                bundle.wheelMesh.drawLit(litShader)
                GLES20.glUniform4f(litShader.uColorTint, rim.r, rim.g, rim.b, 1f)
                customRimMesh.drawLit(litShader)
            }

            unlitShader.use()
            GLES20.glUniform1f(unlitShader.uUseTexture, 0f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(unlitShader.uColor, headlight.r, headlight.g, headlight.b, 1f)
            bundle.headlightsMesh.drawUnlit(unlitShader)

            val brakeBright = if (r.braking || r.drifting) 1.0f else 0.48f
            GLES20.glUniform4f(unlitShader.uColor, brakeBright, 0.12f * brakeBright, 0.16f * brakeBright, 1f)
            bundle.brakeLightsMesh.drawUnlit(unlitShader)
            flameZ = 2.25f
        }

        if (r.nitroActive || r.boostTimer > 0f) {
            val pulse = 0.85f + sin(engine.elapsedTimeSec * 45f) * 0.25f
            for (sx in listOf(-0.36f, 0.36f)) {
                Matrix.setIdentityM(wheelMatrix, 0)
                Matrix.translateM(wheelMatrix, 0, r.worldPos.x, r.worldPos.y, r.worldPos.z)
                Matrix.rotateM(wheelMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.translateM(wheelMatrix, 0, sx, 0.34f, flameZ)
                Matrix.scaleM(wheelMatrix, 0, 1.0f, 1.0f, pulse * 1.45f)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, wheelMatrix, 0)
                GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(unlitShader.uColor, flame.r, flame.g, flame.b, 0.88f)
                flameMesh.drawUnlit(unlitShader)
            }
        }
    }

    private fun drawAmbientWeather(theme: TrackTheme) {
        val (r, g, b, fall) = when (theme) {
            TrackTheme.SAKURA_DAY -> floatArrayOf(1.0f, 0.72f, 0.84f, 1.6f)
            TrackTheme.ALPINE_SNOW -> floatArrayOf(0.96f, 0.98f, 1.0f, 2.4f)
            TrackTheme.METRO_RAIN -> floatArrayOf(0.55f, 0.82f, 1.0f, 12.0f)
            TrackTheme.DESERT_OASIS, TrackTheme.CANYON_SUNSET -> floatArrayOf(0.96f, 0.72f, 0.38f, 0.8f)
            else -> return
        }
        unlitShader.use()
        GLES20.glUniform1f(unlitShader.uUseTexture, 0f)
        GLES20.glDepthMask(false)
        val t = engine.elapsedTimeSec
        for (i in 0 until 24) {
            val px = camX + (((i * 37f + t * 4f) % 46f) - 23f)
            val pz = camZ + (((i * 23f + t * 6f) % 46f) - 23f)
            val py = camY + 12f - ((t * fall + i * 2.1f) % 18f)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, px, py, pz)
            val sy = if (theme == TrackTheme.METRO_RAIN) 0.65f else 0.16f
            Matrix.scaleM(modelMatrix, 0, 0.10f, sy, 0.10f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(unlitShader.uColor, r, g, b, 0.65f)
            particleBoxMesh.drawUnlit(unlitShader)
        }
        GLES20.glDepthMask(true)
    }

    private fun drawParticles() {
        unlitShader.use()
        GLES20.glUniform1f(unlitShader.uUseTexture, 0f)
        GLES20.glDepthMask(false)
        for (p in engine.particles) {
            if (!p.active) continue
            val t = (p.life / p.maxLife).coerceIn(0f, 1f)
            val s = p.size * (0.4f + (1f - t) * 1.1f)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, p.y, p.z)
            Matrix.scaleM(modelMatrix, 0, s, s, s)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(unlitShader.uColor, p.r, p.g, p.b, t * 0.85f)
            particleBoxMesh.drawUnlit(unlitShader)
        }
        GLES20.glDepthMask(true)
    }

    private fun drawSpeedStreaks3D(player: RacerState) {
        if (engine.phase != RacePhase.RACING && engine.phase != RacePhase.FREE_ROAM) return
        val kmh = abs(player.speed) * 3.85f
        val isNitro = player.nitroActive || player.boostTimer > 0f
        if (kmh < 100f && !isNitro) return
        val intensity = ((kmh - 90f) / 150f).coerceIn(if (isNitro) 0.55f else 0.14f, 1.0f)

        unlitShader.use()
        GLES20.glUniform1f(unlitShader.uUseTexture, 0f)
        GLES20.glDepthMask(false)
        val t = engine.elapsedTimeSec
        val yawDeg = Math.toDegrees(player.yawRad.toDouble()).toFloat()
        val streakCount = 24
        for (i in 0 until streakCount) {
            val seed = (i * 0.6180339f) % 1f
            val angle = seed * 2f * PI.toFloat()
            val radius = 3.6f + (i % 4) * 1.45f
            val lateralOff = cos(angle) * radius
            val upOff = (sin(angle) * 0.55f + 0.62f) * radius
            val cycle = (t * (2.6f + intensity * 2.8f) + i * 0.37f) % 1f
            val alongFwd = 18f - cycle * 30f
            val wx = player.worldPos.x + player.forward.x * alongFwd + player.right.x * lateralOff
            val wy = player.worldPos.y + upOff.coerceAtLeast(0.45f)
            val wz = player.worldPos.z + player.forward.z * alongFwd + player.right.z * lateralOff
            val fade = sin(cycle * PI.toFloat()).coerceIn(0f, 1f)
            val alpha = fade * intensity * (if (isNitro) 0.72f else 0.44f)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, wx, wy, wz)
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, 0.055f, 0.045f, 3.6f + intensity * 4.8f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlitShader.uMvp, 1, false, mvpMatrix, 0)
            if (isNitro && i % 2 == 0) {
                GLES20.glUniform4f(unlitShader.uColor, 0.08f, 0.96f, 1.0f, alpha)
            } else if (kmh > 200f && i % 4 == 0) {
                GLES20.glUniform4f(unlitShader.uColor, 1.0f, 0.56f, 0.16f, alpha)
            } else {
                GLES20.glUniform4f(unlitShader.uColor, 0.94f, 0.97f, 1.0f, alpha * 0.85f)
            }
            particleBoxMesh.drawUnlit(unlitShader)
        }
        GLES20.glDepthMask(true)
    }

    private fun updateCamera(dt: Float, racers: List<RacerState>) {
        val player = racers.firstOrNull { it.isPlayer } ?: return
        val phase = engine.phase
        val targetX: Float; val targetY: Float; val targetZ: Float
        val tlX: Float; val tlY: Float; val tlZ: Float
        var targetFov = 58f

        when (phase) {
            RacePhase.MENU_ORBIT -> {
                val angle = engine.elapsedTimeSec * 0.28f + 0.55f
                targetX = player.worldPos.x + sin(angle) * 10.5f
                targetY = player.worldPos.y + 3.4f
                targetZ = player.worldPos.z + cos(angle) * 10.5f
                tlX = player.worldPos.x + 1.2f; tlY = player.worldPos.y + 1.0f; tlZ = player.worldPos.z
                targetFov = 50f
            }
            RacePhase.GARAGE_ORBIT -> {
                val r = 7.4f; val p = engine.garagePitch; val y = engine.garageYawOffset
                targetX = player.worldPos.x + sin(y) * cos(p) * r
                targetY = player.worldPos.y + 1.15f + sin(p) * r
                targetZ = player.worldPos.z + cos(y) * cos(p) * r
                tlX = player.worldPos.x + 1.1f; tlY = player.worldPos.y + 0.8f; tlZ = player.worldPos.z
                targetFov = 48f
            }
            RacePhase.FINISHED -> {
                val angle = engine.elapsedTimeSec * 0.52f
                targetX = player.worldPos.x + sin(angle) * 9.2f
                targetY = player.worldPos.y + 3.2f
                targetZ = player.worldPos.z + cos(angle) * 9.2f
                tlX = player.worldPos.x; tlY = player.worldPos.y + 0.9f; tlZ = player.worldPos.z
                targetFov = 52f
            }
            RacePhase.FREE_ROAM -> {
                val kmh = abs(player.speed) * 3.85f
                val rush = ((kmh - 100f) / 160f).coerceIn(0f, 1f)
                when (engine.freeRoamCameraMode) {
                    1 -> { // Aerial city overview
                        targetX = player.worldPos.x - player.forward.x * 16f
                        targetY = player.worldPos.y + 18f
                        targetZ = player.worldPos.z - player.forward.z * 16f
                        tlX = player.worldPos.x + player.forward.x * 8f
                        tlY = player.worldPos.y + 1f
                        tlZ = player.worldPos.z + player.forward.z * 8f
                        targetFov = 62f + rush * 8f
                    }
                    2 -> { // Low bumper adrenaline camera
                        targetX = player.worldPos.x - player.forward.x * 3.0f
                        targetY = player.worldPos.y + 1.35f
                        targetZ = player.worldPos.z - player.forward.z * 3.0f
                        tlX = player.worldPos.x + player.forward.x * 20f
                        tlY = player.worldPos.y + 1.2f
                        tlZ = player.worldPos.z + player.forward.z * 20f
                        targetFov = 68f + rush * 14f
                    }
                    else -> { // Classic chase camera with speed squat & FOV punch
                        targetX = player.worldPos.x - player.forward.x * (8.6f + rush * 1.1f)
                        targetY = player.worldPos.y + 3.65f - rush * 0.55f
                        targetZ = player.worldPos.z - player.forward.z * (8.6f + rush * 1.1f)
                        tlX = player.worldPos.x + player.forward.x * 14f
                        tlY = player.worldPos.y + 1.25f
                        tlZ = player.worldPos.z + player.forward.z * 14f
                        targetFov = 58f + rush * 22f + (if (player.nitroActive) 9f else 0f)
                    }
                }
            }
            else -> {
                val kmh = player.speed * 3.85f
                val rush = ((kmh - 100f) / 140f).coerceIn(0f, 1f)
                val nitroBoost = if (player.nitroActive || player.boostTimer > 0f) 1f else 0f
                val chaseDist = 8.1f + rush * 1.05f + nitroBoost * 0.65f
                val chaseHeight = 3.45f - rush * 0.50f
                targetX = player.worldPos.x - player.forward.x * chaseDist + player.right.x * (-player.slipAngle * 2.5f)
                targetY = player.worldPos.y + chaseHeight
                targetZ = player.worldPos.z - player.forward.z * chaseDist + player.right.z * (-player.slipAngle * 2.5f)
                tlX = player.worldPos.x + player.forward.x * 14f
                tlY = player.worldPos.y + 1.28f
                tlZ = player.worldPos.z + player.forward.z * 14f
                targetFov = (58f + rush * 22f + nitroBoost * 11f).coerceAtMost(92f)
            }
        }

        if (!camInitialized) {
            camX = targetX; camY = targetY; camZ = targetZ
            lookX = tlX; lookY = tlY; lookZ = tlZ
            currentFov = targetFov; camInitialized = true
        } else {
            val k = (dt * (if (phase == RacePhase.GARAGE_ORBIT) 10f else 6.8f)).coerceIn(0f, 1f)
            camX += (targetX - camX) * k; camY += (targetY - camY) * k; camZ += (targetZ - camZ) * k
            lookX += (tlX - lookX) * (dt * 9.5f).coerceIn(0f, 1f)
            lookY += (tlY - lookY) * (dt * 9.5f).coerceIn(0f, 1f)
            lookZ += (tlZ - lookZ) * (dt * 9.5f).coerceIn(0f, 1f)
            currentFov += (targetFov - currentFov) * (dt * 6f).coerceIn(0f, 1f)
        }

        val kmhNow = abs(player.speed) * 3.85f
        val speedShake = if ((phase == RacePhase.RACING || phase == RacePhase.FREE_ROAM) && kmhNow > 145f) {
            ((kmhNow - 145f) / 140f).coerceIn(0f, 0.24f) + (if (player.nitroActive) 0.14f else 0f)
        } else 0f
        val totalShake = maxOf(engine.cameraShake, speedShake)
        if (totalShake > 0.01f && (phase == RacePhase.RACING || phase == RacePhase.FREE_ROAM)) {
            val s = totalShake * 0.24f
            camX += sin(engine.elapsedTimeSec * 61f) * s
            camY += cos(engine.elapsedTimeSec * 53f) * s
        }
    }

    private fun setModelUniforms(model: FloatArray) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, model, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uModel, 1, false, model, 0)
        normalMatrix[0] = model[0]; normalMatrix[1] = model[1]; normalMatrix[2] = model[2]
        normalMatrix[3] = model[4]; normalMatrix[4] = model[5]; normalMatrix[5] = model[6]
        normalMatrix[6] = model[8]; normalMatrix[7] = model[9]; normalMatrix[8] = model[10]
        GLES20.glUniformMatrix3fv(litShader.uNormalMat, 1, false, normalMatrix, 0)
    }
}
