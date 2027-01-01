package com.example.engine.gl

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import com.example.data.AppScreen
import com.example.data.CameraMode
import com.example.data.CarBodyStyle
import com.example.data.GameCatalog
import com.example.data.NeonPreset
import com.example.data.PaintPreset
import com.example.data.RaceHudSnapshot
import com.example.data.RaceSettings
import com.example.data.TimeOfDay
import com.example.data.WeatherType
import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.engine.physics.CarPhysicsState
import com.example.engine.physics.RaceController
import com.example.engine.track.TrackBuilder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private class Particle(
    var x: Float = 0f, var y: Float = 0f, var z: Float = 0f,
    var vx: Float = 0f, var vy: Float = 0f, var vz: Float = 0f,
    var r: Float = 1f, var g: Float = 1f, var b: Float = 1f,
    var alpha: Float = 0f, var size: Float = 1f,
    var life: Float = 0f, var maxLife: Float = 1f
)

class NegmGlRenderer(
    val raceController: RaceController,
    private val onLoadProgress: (Float, String) -> Unit,
    private val onHudUpdate: (RaceHudSnapshot) -> Unit,
    private val onGlError: (String) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile var currentScreen: AppScreen = AppScreen.LOADING
    @Volatile var selectedCarId: String = "negm_gtr"
    @Volatile var selectedPaintId: String = "crimson"
    @Volatile var selectedNeonId: String = "red"
    @Volatile var selectedTrackId: String = "metro_night"
    @Volatile var desiredSettings: RaceSettings = RaceSettings()
    @Volatile var garageYawOffset: Float = 0f

    private var activeTrackId: String = ""
    private var activeTime: TimeOfDay? = null
    private var activeWeather: WeatherType? = null
    private var pendingRaceRestart = false
    private var pendingTrackRebuild = false

    // GPU programs & meshes
    private lateinit var pbrProgram: GlProgram
    private lateinit var skyProgram: GlProgram
    private lateinit var fxProgram: GlProgram
    private lateinit var postProgram: GlProgram

    private lateinit var skyDome: GlMesh
    private lateinit var groundPlane: GlMesh
    private lateinit var unitBox: GlMesh
    private lateinit var tireMesh: GlMesh
    private lateinit var rimMesh: GlMesh
    private lateinit var caliperMesh: GlMesh
    private lateinit var steeringWheelMesh: GlMesh
    private lateinit var dashboardMesh: GlMesh
    private lateinit var skyscraperMesh: GlMesh
    private lateinit var treeMesh: GlMesh
    private lateinit var lampPoleMesh: GlMesh
    private lateinit var lampHeadMesh: GlMesh
    private lateinit var trafficLightMesh: GlMesh

    private val carPacks = HashMap<CarBodyStyle, MeshBuilder.CarMeshPack>()

    // Track GPU meshes
    private var roadMesh: GlMesh? = null
    private var curbMesh: GlMesh? = null
    private var barrierMesh: GlMesh? = null
    private var tunnelMesh: GlMesh? = null
    private var tunnelLightMesh: GlMesh? = null
    private var bridgePillarMesh: GlMesh? = null
    private var buildingCount = 0
    private var treeCount = 0
    private var lampCount = 0
    private var trafficLightPositions: List<Pair<Vec3, Float>> = emptyList()

    private var hdriTexId: Int = 0
    private var quadVao: Int = 0
    private var fxVao: Int = 0
    private var fxVbo: Int = 0

    // Capability detection for Ray Tracing
    private var gpuRendererName: String = "Unknown GPU"
    private var supportsHybridRayTrace: Boolean = true
    var activeReflectionModeLabel: String = "IBL + Ray-March"
        private set

    // Particles (smoke, sparks, nitro flames, rain) & persistent tire skid marks
    private val maxParticles = 320
    private val particles = Array(maxParticles) { Particle() }
    private var particleCursor = 0
    private val skidPoints = ArrayList<FloatArray>(400) // x,y,z, alpha
    private val rainDrops = ArrayList<FloatArray>(640)
    private val fxFloatArray = FloatArray(1600 * 8) // pos(3)+color(4)+size(1)
    private val fxBuffer: FloatBuffer = ByteBuffer.allocateDirect(fxFloatArray.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()

    // Reusable matrices
    private val projMat = FloatArray(16)
    private val viewMat = FloatArray(16)
    private val viewProjMat = FloatArray(16)
    private val viewNoTrans = FloatArray(16)
    private val viewProjNoTrans = FloatArray(16)
    private val modelMat = FloatArray(16)
    private val chassisMat = FloatArray(16)
    private val childMat = FloatArray(16)
    private val subChildMat = FloatArray(16)

    // Cached PBR uniform locations
    private var uPbrViewProj = 0
    private var uPbrModel = 0
    private var uPbrUseInst = 0
    private var uPbrTime = 0
    private var uPbrCamPos = 0
    private var uPbrBaseColor = 0
    private var uPbrMetallic = 0
    private var uPbrRoughness = 0
    private var uPbrClearCoat = 0
    private var uPbrClearCoatRough = 0
    private var uPbrEmissiveColor = 0
    private var uPbrEmissiveStrength = 0
    private var uPbrMatMode = 0
    private var uPbrSunDir = 0
    private var uPbrSunColor = 0
    private var uPbrSkyTop = 0
    private var uPbrSkyHorizon = 0
    private var uPbrFogColor = 0
    private var uPbrFogDensity = 0
    private var uPbrWetness = 0
    private var uPbrRayTrace = 0
    private var uPbrExposure = 0
    private var uPbrHlPos = 0
    private var uPbrHlDir = 0
    private var uPbrHlPower = 0
    private var uPbrNeonPos = 0
    private var uPbrNeonColor = 0
    private var uPbrNeonPower = 0
    private var uPbrHdriMap = 0
    private var uPbrUseHdri = 0

    private var surfaceWidth = 1280
    private var surfaceHeight = 720
    private var lastFrameNs = 0L
    private var elapsedTime = 0f
    private var hudEmitAccum = 0f
    private var fpsFrameCount = 0
    private var fpsAccum = 0f
    private var currentFps = 60
    private val rng = Random(42)
    private var isInitialized = false
    private var initStage = -1

    fun requestStartRace() {
        pendingRaceRestart = true
    }

    fun requestTrackRebuild() {
        pendingTrackRebuild = true
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        try {
            // Keep onSurfaceCreated ultra-fast (<5ms) so SurfaceView commits its first buffer
            // immediately and never hits Android's 1000ms SurfaceSyncGroup timeout.
            gpuRendererName = GLES30.glGetString(GLES30.GL_RENDERER) ?: "GLES3 GPU"
            val glVersion = GLES30.glGetString(GLES30.GL_VERSION) ?: ""
            supportsHybridRayTrace = glVersion.contains("3.") && !gpuRendererName.contains("Mali-400", ignoreCase = true)

            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthFunc(GLES30.GL_LEQUAL)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glClearColor(0.03f, 0.04f, 0.07f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

            isInitialized = false
            initStage = -1
            lastFrameNs = System.nanoTime()
            onLoadProgress(0.10f, "فحص معالج الرسومات...")
        } catch (t: Throwable) {
            Log.e("NegmGL", "Fatal GL init error", t)
            onGlError("تعذر تهيئة محرك 3D: ${t.message}")
        }
    }

    private fun runNextInitStage() {
        try {
            when (initStage) {
                -1 -> {
                    // Frame 0 already cleared and committed; advance to shader compile on next frame
                    onLoadProgress(0.14f, "جاهز لتهيئة محرك 3D...")
                }
                0 -> {
                    pbrProgram = GlProgram(Shaders.PBR_VERTEX, Shaders.PBR_FRAGMENT, "PBR")
                    cachePbrUniforms()
                    onLoadProgress(0.26f, "ترجمة شيدرات PBR و Clear Coat...")
                }
                1 -> {
                    skyProgram = GlProgram(Shaders.SKY_VERTEX, Shaders.SKY_FRAGMENT, "SKY")
                    fxProgram = GlProgram(Shaders.FX_VERTEX, Shaders.FX_FRAGMENT, "FX")
                    postProgram = GlProgram(Shaders.POST_OVERLAY_VERTEX, Shaders.POST_OVERLAY_FRAGMENT, "POST")
                    createQuadVao()
                    createFxVao()
                    onLoadProgress(0.42f, "تجهيز معالجة ACES و Motion Blur...")
                }
                2 -> {
                    rebuildHdriIfNeeded(force = true)
                    onLoadProgress(0.56f, "توليد إضاءة HDRI البيئية...")
                }
                3 -> {
                    skyDome = MeshBuilder.buildSkyDome()
                    groundPlane = MeshBuilder.buildGroundPlane()
                    unitBox = MeshBuilder.buildBoxUnit()
                    tireMesh = MeshBuilder.buildWheelTire()
                    rimMesh = MeshBuilder.buildWheelRim()
                    caliperMesh = MeshBuilder.buildBrakeCaliper()
                    steeringWheelMesh = MeshBuilder.buildSteeringWheel()
                    dashboardMesh = MeshBuilder.buildDashboard()
                    skyscraperMesh = MeshBuilder.buildSkyscraper()
                    treeMesh = MeshBuilder.buildTree()
                    lampPoleMesh = MeshBuilder.buildStreetLightPole()
                    lampHeadMesh = MeshBuilder.buildLightHead()
                    trafficLightMesh = MeshBuilder.buildTrafficLightHousing()
                    onLoadProgress(0.72f, "بناء المجسمات والمدينة ثلاثية الأبعاد...")
                }
                4 -> {
                    carPacks.clear()
                    val activeSpec = GameCatalog.carById(selectedCarId)
                    ensureCarPack(activeSpec.bodyStyle)
                    onLoadProgress(0.86f, "تجهيز هيكل السيارة بـ Subdivision & Bevel...")
                }
                5 -> {
                    initRainPool()
                    rebuildTrackAndRace()
                    isInitialized = true
                    lastFrameNs = System.nanoTime()
                    onLoadProgress(1.0f, "جاهز للسباق!")
                }
            }
            initStage++
        } catch (t: Throwable) {
            Log.e("NegmGL", "Fatal GL staged init error at stage $initStage", t)
            onGlError("تعذر تهيئة محرك 3D: ${t.message}")
            initStage = 99
        }
    }

    private fun ensureCarPack(style: CarBodyStyle): MeshBuilder.CarMeshPack {
        carPacks[style]?.let { return it }
        val spec = GameCatalog.cars.find { it.bodyStyle == style } ?: GameCatalog.cars.first()
        val pack = MeshBuilder.buildCarMeshPack(
            spec.bodyStyle, spec.width, spec.length, spec.height, spec.spoilerHeight
        )
        carPacks[style] = pack
        return pack
    }

    private fun cachePbrUniforms() {
        uPbrViewProj = pbrProgram.uniform("uViewProj")
        uPbrModel = pbrProgram.uniform("uModel")
        uPbrUseInst = pbrProgram.uniform("uUseInstancing")
        uPbrTime = pbrProgram.uniform("uTime")
        uPbrCamPos = pbrProgram.uniform("uCamPos")
        uPbrBaseColor = pbrProgram.uniform("uBaseColor")
        uPbrMetallic = pbrProgram.uniform("uMetallic")
        uPbrRoughness = pbrProgram.uniform("uRoughness")
        uPbrClearCoat = pbrProgram.uniform("uClearCoat")
        uPbrClearCoatRough = pbrProgram.uniform("uClearCoatRoughness")
        uPbrEmissiveColor = pbrProgram.uniform("uEmissiveColor")
        uPbrEmissiveStrength = pbrProgram.uniform("uEmissiveStrength")
        uPbrMatMode = pbrProgram.uniform("uMaterialMode")
        uPbrSunDir = pbrProgram.uniform("uSunDir")
        uPbrSunColor = pbrProgram.uniform("uSunColor")
        uPbrSkyTop = pbrProgram.uniform("uSkyTopColor")
        uPbrSkyHorizon = pbrProgram.uniform("uSkyHorizonColor")
        uPbrFogColor = pbrProgram.uniform("uFogColor")
        uPbrFogDensity = pbrProgram.uniform("uFogDensity")
        uPbrWetness = pbrProgram.uniform("uWetness")
        uPbrRayTrace = pbrProgram.uniform("uRayTraceMode")
        uPbrExposure = pbrProgram.uniform("uExposure")
        uPbrHlPos = pbrProgram.uniform("uHeadlightPos")
        uPbrHlDir = pbrProgram.uniform("uHeadlightDir")
        uPbrHlPower = pbrProgram.uniform("uHeadlightPower")
        uPbrNeonPos = pbrProgram.uniform("uNeonPos")
        uPbrNeonColor = pbrProgram.uniform("uNeonColor")
        uPbrNeonPower = pbrProgram.uniform("uNeonPower")
        uPbrHdriMap = pbrProgram.uniform("uHdriMap")
        uPbrUseHdri = pbrProgram.uniform("uUseHdri")
    }

    private fun createQuadVao() {
        val verts = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val vaos = IntArray(1); val vbos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(1, vbos, 0)
        quadVao = vaos[0]
        GLES30.glBindVertexArray(quadVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[0])
        val fb = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fb.put(verts).position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, fb, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)
    }

    private fun createFxVao() {
        val vaos = IntArray(1); val vbos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(1, vbos, 0)
        fxVao = vaos[0]; fxVbo = vbos[0]
        GLES30.glBindVertexArray(fxVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, fxVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, fxFloatArray.size * 4, null, GLES30.GL_DYNAMIC_DRAW)
        val stride = 8 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, stride, 7 * 4)
        GLES30.glBindVertexArray(0)
    }

    private fun initRainPool() {
        rainDrops.clear()
        for (i in 0 until 620) {
            rainDrops.add(
                floatArrayOf(
                    (rng.nextFloat() - 0.5f) * 60f,
                    rng.nextFloat() * 24f,
                    (rng.nextFloat() - 0.5f) * 60f,
                    18f + rng.nextFloat() * 10f
                )
            )
        }
    }

    private fun rebuildHdriIfNeeded(force: Boolean = false) {
        val t = desiredSettings.timeOfDay
        val w = desiredSettings.weather
        if (!force && t == activeTime && w == activeWeather) return
        if (hdriTexId != 0) GLES30.glDeleteTextures(1, intArrayOf(hdriTexId), 0)
        hdriTexId = HdriEnvironment.generateHdriTexture(t, w)
        activeTime = t
        activeWeather = w
    }

    private fun rebuildTrackAndRace() {
        roadMesh?.dispose(); curbMesh?.dispose(); barrierMesh?.dispose()
        tunnelMesh?.dispose(); tunnelLightMesh?.dispose(); bridgePillarMesh?.dispose()

        raceController.setupRace(selectedTrackId, selectedCarId, selectedPaintId, desiredSettings)
        val geom = TrackBuilder.buildTrackGeometry(raceController.track)
        roadMesh = geom.road.toGlMesh()
        curbMesh = geom.curbs.toGlMesh()
        barrierMesh = geom.barriers.toGlMesh()
        tunnelMesh = geom.tunnels.toGlMesh()
        tunnelLightMesh = geom.tunnelLights.toGlMesh()
        bridgePillarMesh = geom.bridgePillars.toGlMesh()

        buildingCount = geom.buildingCount
        treeCount = geom.treeCount
        lampCount = geom.lampCount
        trafficLightPositions = geom.trafficLightPositions

        skyscraperMesh.uploadInstances(geom.buildingInstances, buildingCount)
        treeMesh.uploadInstances(geom.treeInstances, treeCount)
        lampPoleMesh.uploadInstances(geom.lampInstances, lampCount)
        lampHeadMesh.uploadInstances(geom.lampHeadInstances, lampCount)

        skidPoints.clear()
        particles.forEach { it.life = 0f }
        activeTrackId = selectedTrackId
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (!isInitialized) {
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
            if (initStage <= 5) {
                runNextInitStage()
            }
            return
        }
        try {
            val now = System.nanoTime()
            val dt = ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            lastFrameNs = now
            elapsedTime += dt

            // FPS counter
            fpsFrameCount++
            fpsAccum += dt
            if (fpsAccum >= 0.5f) {
                currentFps = (fpsFrameCount / fpsAccum).toInt().coerceIn(1, 144)
                fpsFrameCount = 0
                fpsAccum = 0f
            }

            // Handle dynamic track/settings rebuilds on GL thread safely
            rebuildHdriIfNeeded()
            if (pendingTrackRebuild || activeTrackId != selectedTrackId) {
                pendingTrackRebuild = false
                rebuildTrackAndRace()
            }
            if (pendingRaceRestart) {
                pendingRaceRestart = false
                skidPoints.clear()
                particles.forEach { it.life = 0f }
                raceController.setupRace(selectedTrackId, selectedCarId, selectedPaintId, desiredSettings)
            }
            raceController.settings = desiredSettings

            val isRacingView = currentScreen == AppScreen.RACE
            val aspect = surfaceWidth.toFloat() / surfaceHeight.toFloat()
            val lighting = HdriEnvironment.presetFor(desiredSettings.timeOfDay, desiredSettings.weather)
            val wetness = if (desiredSettings.weather == WeatherType.RAIN) 0.96f else if (desiredSettings.timeOfDay == TimeOfDay.NIGHT) 0.34f else 0.10f
            val rtActive = desiredSettings.rayTracingEnabled && desiredSettings.quality.allowRayTracing && supportsHybridRayTrace
            activeReflectionModeLabel = if (rtActive) "Hybrid Ray-Trace + HDRI" else "HDRI IBL Fallback"

            val playerPaint = GameCatalog.paintById(selectedPaintId)
            val playerNeon = GameCatalog.neonById(selectedNeonId)
            val playerSpec = GameCatalog.carById(selectedCarId)

            val eye: Vec3
            val target: Vec3
            val fovDeg: Float

            if (isRacingView) {
                raceController.update(dt)
                updateParticlesAndSkids(dt)
                eye = raceController.cameraRig.eye
                target = raceController.cameraRig.target
                fovDeg = raceController.cameraRig.fovDeg
            } else {
                // Smooth cinematic 3D turntable camera over the live car in the city!
                val p = raceController.playerCar.pos
                val orbit = if (currentScreen == AppScreen.GARAGE || currentScreen == AppScreen.CARS) {
                    garageYawOffset + elapsedTime * 0.28f
                } else {
                    elapsedTime * 0.18f + 0.5f
                }
                val dist = if (currentScreen == AppScreen.GARAGE || currentScreen == AppScreen.CARS) 5.5f else 6.6f
                eye = p + Vec3(sin(orbit) * dist, 1.85f + sin(elapsedTime * 0.4f) * 0.18f, cos(orbit) * dist)
                target = p + Vec3(0f, 0.72f, 0f)
                fovDeg = 50f
                // Spin rims slightly on showcase for gleam
                raceController.playerCar.wheelSpinRad += dt * 0.35f
            }

            Mat4.perspective(projMat, fovDeg, aspect, 0.35f, 820f)
            Mat4.lookAt(viewMat, eye, target, Vec3(0f, 1f, 0f))
            Mat4.multiply(viewProjMat, projMat, viewMat)

            // No-translation view matrix for Sky Dome
            Mat4.copy(viewMat, viewNoTrans)
            viewNoTrans[12] = 0f; viewNoTrans[13] = 0f; viewNoTrans[14] = 0f
            Mat4.multiply(viewProjNoTrans, projMat, viewNoTrans)

            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

            // 1. Render Sky Dome & HDRI Atmosphere
            skyProgram.use()
            GLES30.glDepthMask(false)
            GLES30.glUniformMatrix4fv(skyProgram.uniform("uViewProjNoTrans"), 1, false, viewProjNoTrans, 0)
            GLES30.glUniform3fv(skyProgram.uniform("uSunDir"), 1, lighting.sunDir, 0)
            GLES30.glUniform3fv(skyProgram.uniform("uSunColor"), 1, lighting.sunColor, 0)
            GLES30.glUniform3fv(skyProgram.uniform("uSkyTopColor"), 1, lighting.skyTop, 0)
            GLES30.glUniform3fv(skyProgram.uniform("uSkyHorizonColor"), 1, lighting.skyHorizon, 0)
            GLES30.glUniform1f(skyProgram.uniform("uExposure"), lighting.exposure)
            GLES30.glUniform1f(skyProgram.uniform("uTime"), elapsedTime)
            GLES30.glUniform1f(skyProgram.uniform("uIsNight"), lighting.isNight)
            skyDome.draw()
            GLES30.glDepthMask(true)

            // 2. Configure PBR + Clear Coat + HDRI + Hybrid Ray Tracing Shader
            pbrProgram.use()
            GLES30.glUniformMatrix4fv(uPbrViewProj, 1, false, viewProjMat, 0)
            GLES30.glUniform1f(uPbrTime, elapsedTime)
            GLES30.glUniform3f(uPbrCamPos, eye.x, eye.y, eye.z)
            GLES30.glUniform3fv(uPbrSunDir, 1, lighting.sunDir, 0)
            GLES30.glUniform3fv(uPbrSunColor, 1, lighting.sunColor, 0)
            GLES30.glUniform3fv(uPbrSkyTop, 1, lighting.skyTop, 0)
            GLES30.glUniform3fv(uPbrSkyHorizon, 1, lighting.skyHorizon, 0)
            GLES30.glUniform3fv(uPbrFogColor, 1, lighting.fogColor, 0)
            GLES30.glUniform1f(uPbrFogDensity, lighting.fogDensity)
            GLES30.glUniform1f(uPbrWetness, wetness)
            GLES30.glUniform1f(uPbrRayTrace, if (rtActive) 1.0f else 0.0f)
            GLES30.glUniform1f(uPbrExposure, lighting.exposure)

            // Bind HDRI texture
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, hdriTexId)
            GLES30.glUniform1i(uPbrHdriMap, 0)
            GLES30.glUniform1i(uPbrUseHdri, 1)

            // Player Car Headlight & Underglow dynamic lights
            val pc = raceController.playerCar
            val hlOrigin = pc.pos + pc.forwardVec * 2.1f + Vec3(0f, 0.72f, 0f)
            val hlPower = if (desiredSettings.timeOfDay == TimeOfDay.NIGHT) 1.65f else if (desiredSettings.timeOfDay == TimeOfDay.SUNSET) 0.9f else 0.25f
            GLES30.glUniform3f(uPbrHlPos, hlOrigin.x, hlOrigin.y, hlOrigin.z)
            GLES30.glUniform3f(uPbrHlDir, pc.forwardVec.x, -0.14f, pc.forwardVec.z)
            GLES30.glUniform1f(uPbrHlPower, hlPower)
            GLES30.glUniform3f(uPbrNeonPos, pc.pos.x, pc.pos.y + 0.15f, pc.pos.z)
            GLES30.glUniform3f(uPbrNeonColor, playerNeon.r, playerNeon.g, playerNeon.b)
            GLES30.glUniform1f(uPbrNeonPower, if (playerNeon.enabled) 1.25f else 0f)

            // 3. Draw Static World Geometry (Ground, Road, Curbs, Barriers, Bridges, Tunnels)
            GLES30.glUniform1i(uPbrUseInst, 0)
            Mat4.identity(modelMat)
            GLES30.glUniformMatrix4fv(uPbrModel, 1, false, modelMat, 0)

            // Base city ground
            setMat(0.35f, 0.37f, 0.42f, 0.05f, 0.92f, 0f, 0.5f, 0f, 0f, 0f, 0f, 0)
            groundPlane.draw()

            // Multi-lane asphalt road with wet rain puddle reflections
            setMat(1f, 1f, 1f, 0.0f, 0.70f, wetness * 0.85f, 0.05f, 0f, 0f, 0f, 0f, 1)
            roadMesh?.draw()

            // Raised beveled racing curbs
            setMat(1f, 1f, 1f, 0.0f, 0.52f, wetness * 0.35f, 0.15f, 0f, 0f, 0f, 0f, 5)
            curbMesh?.draw()

            // Concrete barriers & Start/Finish Arch
            setMat(1f, 1f, 1f, 0.12f, 0.62f, wetness * 0.25f, 0.2f, 0f, 0f, 0f, 0f, 0)
            barrierMesh?.draw()
            bridgePillarMesh?.draw()
            tunnelMesh?.draw()

            // Emissive Tunnel LED Strips & Start Gantry Banner
            setMat(1f, 1f, 1f, 0f, 0.2f, 0f, 0.1f, 1f, 1f, 1f, 2.8f, 0)
            tunnelLightMesh?.draw()

            // 4. Draw GPU-Instanced City (Skyscrapers, Trees, Street Lights!)
            val densityScale = desiredSettings.quality.instanceScale
            GLES30.glUniform1i(uPbrUseInst, 1)

            // Skyscrapers with emissive glowing windows
            setMat(0.85f, 0.88f, 0.96f, 0.35f, 0.32f, 0.45f, 0.18f, 0f, 0f, 0f, 0f, 2)
            skyscraperMesh.drawInstanced((buildingCount * densityScale).toInt().coerceAtLeast(10))

            // Boulevard Trees
            setMat(1f, 1f, 1f, 0.0f, 0.85f, 0f, 0.5f, 0f, 0f, 0f, 0f, 0)
            treeMesh.drawInstanced((treeCount * densityScale).toInt().coerceAtLeast(8))

            // Street Light Poles
            setMat(1f, 1f, 1f, 0.85f, 0.35f, 0f, 0.3f, 0f, 0f, 0f, 0f, 0)
            lampPoleMesh.drawInstanced((lampCount * densityScale).toInt().coerceAtLeast(8))

            // Glowing Street Lamp Heads (emissive warmer at night/sunset)
            val lampGlow = if (desiredSettings.timeOfDay == TimeOfDay.DAY) 0.4f else 2.6f
            setMat(1f, 0.92f, 0.72f, 0f, 0.2f, 0f, 0.1f, 1.0f, 0.86f, 0.58f, lampGlow, 0)
            lampHeadMesh.drawInstanced((lampCount * densityScale).toInt().coerceAtLeast(8))

            // 5. Traffic Lights (cycling Red -> Amber -> Green emissive beacons!)
            GLES30.glUniform1i(uPbrUseInst, 0)
            val cyclePhase = ((elapsedTime * 0.35f).toInt()) % 3
            trafficLightPositions.forEach { (pos, yaw) ->
                Mat4.fromTRS(modelMat, pos, yaw)
                GLES30.glUniformMatrix4fv(uPbrModel, 1, false, modelMat, 0)
                setMat(1f, 1f, 1f, 0.72f, 0.42f, 0f, 0.3f, 0f, 0f, 0f, 0f, 0)
                trafficLightMesh.draw()
                // Lit lens
                val lr = if (cyclePhase == 0) 1f else if (cyclePhase == 1) 1f else 0.1f
                val lg = if (cyclePhase == 0) 0.1f else if (cyclePhase == 1) 0.78f else 0.95f
                val lb = if (cyclePhase == 0) 0.15f else if (cyclePhase == 1) 0.05f else 0.25f
                val lensY = if (cyclePhase == 0) 6.52f else if (cyclePhase == 1) 6.10f else 5.68f
                Mat4.fromTRS(childMat, Vec3(4.8f, lensY, -0.24f), 0f, 0f, 0f, 0.28f, 0.28f, 0.08f)
                Mat4.multiply(subChildMat, modelMat, childMat)
                GLES30.glUniformMatrix4fv(uPbrModel, 1, false, subChildMat, 0)
                setMat(lr, lg, lb, 0f, 0.1f, 0f, 0.1f, lr, lg, lb, 3.2f, 0)
                unitBox.draw()
            }

            // 6. Draw Player Articulated 3D Car Rig
            drawCarRig(
                car = raceController.playerCar,
                paint = playerPaint,
                neon = playerNeon,
                style = playerSpec.bodyStyle,
                drawCockpit = isRacingView && raceController.cameraMode == CameraMode.COCKPIT,
                isPlayer = true
            )

            // 7. Draw AI Opponent 3D Cars
            raceController.aiRacers.forEach { ai ->
                drawCarRig(
                    car = ai.car,
                    paint = ai.paint,
                    neon = GameCatalog.neons[4], // off for clean visual separation
                    style = ai.car.spec.bodyStyle,
                    drawCockpit = false,
                    isPlayer = false
                )
            }

            // 8. Draw Ambient Moving City Traffic Cars
            raceController.trafficCars.forEach { tc ->
                Mat4.fromTRS(modelMat, tc.pos + Vec3(0f, 0.58f, 0f), tc.yaw, 0f, 0f, 1.85f, 1.15f, 4.2f)
                GLES30.glUniformMatrix4fv(uPbrModel, 1, false, modelMat, 0)
                setMat(tc.colorR, tc.colorG, tc.colorB, 0.45f, 0.35f, 0.65f, 0.15f, 0f, 0f, 0f, 0f, 0)
                unitBox.draw()
                // Cabin
                Mat4.fromTRS(childMat, Vec3(0f, 0.48f, -0.1f), 0f, 0f, 0f, 0.84f, 0.48f, 0.54f)
                Mat4.multiply(subChildMat, modelMat, childMat)
                GLES30.glUniformMatrix4fv(uPbrModel, 1, false, subChildMat, 0)
                setMat(0.05f, 0.08f, 0.12f, 0.3f, 0.08f, 0.9f, 0.04f, 0f, 0f, 0f, 0f, 3)
                unitBox.draw()
                // Taillights
                Mat4.fromTRS(childMat, Vec3(0f, 0.12f, -0.51f), 0f, 0f, 0f, 0.78f, 0.12f, 0.04f)
                Mat4.multiply(subChildMat, modelMat, childMat)
                GLES30.glUniformMatrix4fv(uPbrModel, 1, false, subChildMat, 0)
                setMat(1f, 0.1f, 0.12f, 0f, 0.2f, 0f, 0.1f, 1f, 0.08f, 0.12f, 2.2f, 0)
                unitBox.draw()
            }

            // 9. Draw FX Particles (Drift Tire Smoke, Collision Sparks, Exhaust Nitro Flames, Rain Streaks, Skid Marks)
            renderFxLayer()

            // 10. Draw Post-Processing Radial Motion Blur + Bloom Vignette + Collision Flash Overlay
            renderPostOverlay(isRacingView)

            // Emit HUD state smoothly (~20 Hz to Compose UI without frame drops)
            hudEmitAccum += dt
            if (isRacingView && hudEmitAccum >= 0.05f) {
                hudEmitAccum = 0f
                onHudUpdate(raceController.buildHudSnapshot(currentFps, activeReflectionModeLabel))
            }
        } catch (t: Throwable) {
            Log.e("NegmGL", "Frame error", t)
        }
    }

    /**
     * Hierarchical CarRig transformation:
     *   World -> Chassis (pitch squat/dive + roll + heave suspension!)
     *            -> Glass canopy, Aero trim, Headlights, Taillights/Brake surge, Neon strip, Exhaust flames
     *            -> Cockpit Dashboard + Rotating Steering Wheel
     *            -> 4x Suspension Wheel Hubs (FL/FR steer angle + independent compression!) -> Tire + Spinning Rim + Non-spinning Brake Caliper!
     */
    private fun drawCarRig(
        car: CarPhysicsState,
        paint: PaintPreset,
        neon: NeonPreset,
        style: CarBodyStyle,
        drawCockpit: Boolean,
        isPlayer: Boolean
    ) {
        val pack = ensureCarPack(style)
        GLES30.glUniform1i(uPbrUseInst, 0)

        // Root chassis matrix with live 4-corner suspension pitch/roll/heave
        Mat4.fromTRS(
            chassisMat,
            car.pos + Vec3(0f, car.heaveY + 0.08f, 0f),
            car.yaw,
            car.pitchRad,
            car.rollRad
        )
        GLES30.glUniformMatrix4fv(uPbrModel, 1, false, chassisMat, 0)

        // Sculpted PBR + Clear Coat Body Paint!
        if (!drawCockpit) {
            setMat(
                paint.r, paint.g, paint.b,
                paint.metallic, paint.roughness,
                paint.clearCoat, 0.06f,
                0f, 0f, 0f, 0f, 0
            )
            pack.body.draw()

            // Tinted Cockpit Glass
            setMat(0.04f, 0.06f, 0.10f, 0.2f, 0.05f, 1.0f, 0.03f, 0f, 0f, 0f, 0f, 3)
            pack.glass.draw()
        } else {
            // In Cockpit view, still render visible hood nose & front dashboard + animated steering wheel!
            setMat(paint.r, paint.g, paint.b, paint.metallic, paint.roughness, paint.clearCoat, 0.06f, 0f, 0f, 0f, 0f, 0)
            Mat4.fromTRS(childMat, Vec3(0f, 0.56f, 1.48f), 0f, -0.06f, 0f, 1.56f, 0.14f, 1.55f)
            Mat4.multiply(subChildMat, chassisMat, childMat)
            GLES30.glUniformMatrix4fv(uPbrModel, 1, false, subChildMat, 0)
            unitBox.draw()

            // Dashboard
            Mat4.fromTRS(childMat, Vec3(0f, 0.72f, 0.72f), 0f, 0f, 0f)
            Mat4.multiply(subChildMat, chassisMat, childMat)
            GLES30.glUniformMatrix4fv(uPbrModel, 1, false, subChildMat, 0)
            setMat(0.14f, 0.15f, 0.18f, 0.15f, 0.65f, 0f, 0.3f, 0f, 0f, 0f, 0f, 0)
            dashboardMesh.draw()

            // Animated Rotating Steering Wheel (aligned to driver on screen-left = +0.34f X!)
            Mat4.fromTRS(childMat, Vec3(0.34f, 0.80f, 0.50f), 0f, -0.22f, car.steeringWheelRad)
            Mat4.multiply(subChildMat, chassisMat, childMat)
            GLES30.glUniformMatrix4fv(uPbrModel, 1, false, subChildMat, 0)
            setMat(1f, 1f, 1f, 0.35f, 0.45f, 0.25f, 0.2f, 0f, 0f, 0f, 0f, 0)
            steeringWheelMesh.draw()
            GLES30.glUniformMatrix4fv(uPbrModel, 1, false, chassisMat, 0)
        }

        // Carbon Aero Trim & GT Wing
        if (!drawCockpit) {
            setMat(0.85f, 0.85f, 0.88f, 0.35f, 0.38f, 0.5f, 0.18f, 0f, 0f, 0f, 0f, 0)
            pack.trim.draw()

            // Headlights (strong white/cool emissive glow)
            val hlGlow = if (desiredSettings.timeOfDay == TimeOfDay.DAY) 1.0f else 3.4f
            setMat(1f, 1f, 1f, 0f, 0.1f, 0f, 0.1f, 0.94f, 0.96f, 1.0f, hlGlow, 0)
            pack.headlights.draw()

            // Taillights & Dynamic Brake Lights (surge intensely when braking or handbraking!)
            val brakeGlow = if (car.isBraking || car.handbrakeActive) 5.2f else 1.85f
            setMat(1f, 0.08f, 0.14f, 0f, 0.1f, 0f, 0.1f, 1.0f, 0.06f, 0.12f, brakeGlow, 0)
            pack.taillights.draw()

            // Exhaust pipes
            setMat(0.72f, 0.75f, 0.80f, 0.95f, 0.22f, 0f, 0.2f, 0f, 0f, 0f, 0f, 0)
            pack.exhaust.draw()

            // Neon underglow side strips
            if (neon.enabled) {
                setMat(neon.r, neon.g, neon.b, 0f, 0.1f, 0f, 0.1f, neon.r, neon.g, neon.b, 3.0f, 0)
                pack.neonStrip.draw()
            }

            // Nitro Exhaust Flame Cones!
            if (car.nitroActive && desiredSettings.bloomEnabled) {
                val flicker = 0.85f + rng.nextFloat() * 0.45f
                for (ex in floatArrayOf(-0.36f, 0.36f)) {
                    Mat4.fromTRS(childMat, Vec3(ex, 0.22f, -car.spec.length * 0.5f - 0.38f * flicker), 0f, 0f, 0f, 0.14f, 0.14f, 0.78f * flicker)
                    Mat4.multiply(subChildMat, chassisMat, childMat)
                    GLES30.glUniformMatrix4fv(uPbrModel, 1, false, subChildMat, 0)
                    setMat(0.1f, 0.9f, 1.0f, 0f, 0.1f, 0f, 0.1f, 0.05f, 0.85f, 1.0f, 4.8f, 0)
                    unitBox.draw()
                }
            }
        }

        // 4 Articulated Wheel Assemblies (FL, FR, RL, RR) with independent suspension travel, steering knuckle & spin!
        if (!drawCockpit) {
            val halfTrack = car.spec.trackWidth * 0.5f
            val frontZ = car.spec.wheelbase * 0.5f
            val rearZ = -car.spec.wheelbase * 0.5f
            val wheelY = car.spec.wheelRadius
            val wheelCoords = arrayOf(
                Triple(+halfTrack, frontZ, true),  // FL (screen-left = +X)
                Triple(-halfTrack, frontZ, true),  // FR (screen-right = -X)
                Triple(+halfTrack, rearZ, false),  // RL
                Triple(-halfTrack, rearZ, false)   // RR
            )

            wheelCoords.forEachIndexed { idx, (wx, wz, isFront) ->
                val comp = car.wheelCompression[idx]
                val steerYaw = if (isFront) car.steerAngle else 0f
                val sideFlip = if (wx < 0f) Math.PI.toFloat() else 0f

                // Non-spinning suspension hub / caliper frame
                Mat4.fromTRS(childMat, Vec3(wx, wheelY + comp * 0.7f, wz), car.yaw + steerYaw, 0f, 0f)
                Mat4.multiply(subChildMat, Mat4.identity(), childMat)
                val worldHubX = car.pos.x + cos(car.yaw) * wx + sin(car.yaw) * wz
                val worldHubZ = car.pos.z - sin(car.yaw) * wx + cos(car.yaw) * wz
                val worldHubPos = Vec3(worldHubX, car.pos.y + wheelY + comp * 0.4f, worldHubZ)

                // Tire & Multi-spoke Rim spin around local X axis (invert sign on 180-deg flipped right wheels so all 4 roll forward)
                val spinSign = if (wx < 0f) -1f else 1f
                Mat4.fromTRS(childMat, worldHubPos, car.yaw + steerYaw + sideFlip, car.wheelSpinRad * spinSign, 0f)
                GLES30.glUniformMatrix4fv(uPbrModel, 1, false, childMat, 0)
                setMat(1f, 1f, 1f, 0.05f, 0.88f, 0f, 0.5f, 0f, 0f, 0f, 0f, 4)
                tireMesh.draw()

                setMat(0.86f, 0.88f, 0.92f, 0.96f, 0.18f, 0.6f, 0.08f, 0f, 0f, 0f, 0f, 0)
                rimMesh.draw()

                // Non-spinning Crimson Brake Caliper (glows orange/red subtly when braking hard!)
                Mat4.fromTRS(childMat, worldHubPos, car.yaw + steerYaw + sideFlip, 0f, 0f)
                GLES30.glUniformMatrix4fv(uPbrModel, 1, false, childMat, 0)
                val calGlow = if (car.isBraking && isPlayer) 1.5f else 0.15f
                setMat(1f, 0.14f, 0.20f, 0.4f, 0.35f, 0.5f, 0.2f, 1f, 0.18f, 0.08f, calGlow, 0)
                caliperMesh.draw()
            }
        }
    }

    private fun updateParticlesAndSkids(dt: Float) {
        val pc = raceController.playerCar
        val quality = desiredSettings.quality

        // Drift tire smoke & persistent tire skid marks
        if (pc.isDrifting || pc.handbrakeActive && pc.speedKmh > 25f) {
            val halfT = pc.spec.trackWidth * 0.44f
            val rearZ = -pc.spec.wheelbase * 0.48f
            for (side in floatArrayOf(-1f, 1f)) {
                val wx = pc.pos.x + cos(pc.yaw) * (side * halfT) + sin(pc.yaw) * rearZ
                val wz = pc.pos.z - sin(pc.yaw) * (side * halfT) + cos(pc.yaw) * rearZ
                val wy = pc.pos.y + 0.08f
                spawnParticle(wx, wy, wz, (rng.nextFloat() - 0.5f) * 1.4f, 1.2f + rng.nextFloat() * 1.1f, (rng.nextFloat() - 0.5f) * 1.4f, 0.85f, 0.86f, 0.90f, 0.42f, 2.2f, 0.65f)
                if (skidPoints.size >= quality.skidLimit) skidPoints.removeAt(0)
                skidPoints.add(floatArrayOf(wx, pc.pos.y + 0.04f, wz, 0.68f))
            }
        }

        // Collision sparks burst!
        raceController.sparkEventPos?.let { sp ->
            raceController.sparkEventPos = null
            repeat(18) {
                spawnParticle(
                    sp.x, sp.y, sp.z,
                    (rng.nextFloat() - 0.5f) * 9f, 2.5f + rng.nextFloat() * 5.5f, (rng.nextFloat() - 0.5f) * 9f,
                    1.0f, 0.72f + rng.nextFloat() * 0.25f, 0.16f, 1.0f, 0.85f, 0.45f
                )
            }
        }

        // Update active particles
        for (p in particles) {
            if (p.life > 0f) {
                p.life -= dt
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.z += p.vz * dt
                p.vy -= 1.8f * dt
                p.size += dt * 1.8f
                p.alpha = (p.life / p.maxLife).coerceIn(0f, 1f) * 0.65f
            }
        }

        // Update 3D Rain streaks around player car
        if (desiredSettings.weather == WeatherType.RAIN && quality.rainCount > 0) {
            val base = pc.pos
            val count = quality.rainCount.coerceAtMost(rainDrops.size)
            for (i in 0 until count) {
                val d = rainDrops[i]
                d[1] -= d[3] * dt
                if (d[1] < -0.5f) {
                    d[0] = (rng.nextFloat() - 0.5f) * 56f
                    d[1] = 18f + rng.nextFloat() * 8f
                    d[2] = (rng.nextFloat() - 0.5f) * 56f
                }
            }
            // Keep raindrops anchored softly in camera space inside renderer
            if (base.y < -1000f) Log.d("NegmGL", "reset")
        }
    }

    private fun spawnParticle(x: Float, y: Float, z: Float, vx: Float, vy: Float, vz: Float, r: Float, g: Float, b: Float, a: Float, size: Float, life: Float) {
        val p = particles[particleCursor]
        particleCursor = (particleCursor + 1) % maxParticles
        p.x = x; p.y = y; p.z = z
        p.vx = vx; p.vy = vy; p.vz = vz
        p.r = r; p.g = g; p.b = b
        p.alpha = a; p.size = size
        p.life = life; p.maxLife = life
    }

    private fun renderFxLayer() {
        var idx = 0
        fun pushVert(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float, a: Float, size: Float) {
            if (idx + 8 >= fxFloatArray.size) return
            fxFloatArray[idx++] = x; fxFloatArray[idx++] = y; fxFloatArray[idx++] = z
            fxFloatArray[idx++] = r; fxFloatArray[idx++] = g; fxFloatArray[idx++] = b; fxFloatArray[idx++] = a
            fxFloatArray[idx++] = size
        }

        // Skid mark dots on asphalt
        val skidStart = idx
        skidPoints.forEach { s ->
            pushVert(s[0], s[1], s[2], 0.04f, 0.04f, 0.05f, s[3], 1.15f)
        }
        val skidVerts = (idx - skidStart) / 8

        // Active smoke & spark particles
        val partStart = idx
        for (p in particles) {
            if (p.life > 0f) {
                pushVert(p.x, p.y, p.z, p.r, p.g, p.b, p.alpha, p.size)
            }
        }
        val partVerts = (idx - partStart) / 8

        // Rain streaks
        val rainStart = idx
        if (desiredSettings.weather == WeatherType.RAIN && desiredSettings.quality.rainCount > 0) {
            val base = raceController.playerCar.pos
            val count = desiredSettings.quality.rainCount.coerceAtMost(rainDrops.size)
            for (i in 0 until count) {
                val d = rainDrops[i]
                val rx = base.x + d[0]; val ry = base.y + d[1]; val rz = base.z + d[2]
                pushVert(rx, ry, rz, 0.72f, 0.85f, 1.0f, 0.42f, 0.25f)
                pushVert(rx, ry - 0.85f, rz, 0.72f, 0.85f, 1.0f, 0.08f, 0.25f)
            }
        }
        val rainVerts = (idx - rainStart) / 8

        if (idx == 0) return

        fxBuffer.clear()
        fxBuffer.put(fxFloatArray, 0, idx)
        fxBuffer.position(0)

        fxProgram.use()
        GLES30.glUniformMatrix4fv(fxProgram.uniform("uViewProj"), 1, false, viewProjMat, 0)
        GLES30.glDepthMask(false)
        GLES30.glBindVertexArray(fxVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, fxVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, idx * 4, fxBuffer)

        GLES30.glUniform1i(fxProgram.uniform("uIsPoint"), 1)
        if (skidVerts > 0) GLES30.glDrawArrays(GLES30.GL_POINTS, skidStart / 8, skidVerts)
        if (partVerts > 0) GLES30.glDrawArrays(GLES30.GL_POINTS, partStart / 8, partVerts)

        if (rainVerts > 0) {
            GLES30.glUniform1i(fxProgram.uniform("uIsPoint"), 0)
            GLES30.glDrawArrays(GLES30.GL_LINES, rainStart / 8, rainVerts)
        }

        GLES30.glBindVertexArray(0)
        GLES30.glDepthMask(true)
    }

    private fun renderPostOverlay(isRacingView: Boolean) {
        val pc = raceController.playerCar
        val speedRatio = if (isRacingView) (pc.speedKmh / 270f).coerceIn(0f, 1.3f) else 0f
        val blurAmt = if (desiredSettings.motionBlurEnabled) desiredSettings.quality.motionBlurScale else 0f
        if (speedRatio < 0.25f && pc.lastCollisionImpulse < 0.01f && !pc.nitroActive) return

        postProgram.use()
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glUniform1f(postProgram.uniform("uSpeedRatio"), speedRatio)
        GLES30.glUniform1f(postProgram.uniform("uNitroActive"), if (pc.nitroActive) 1.0f else 0.0f)
        GLES30.glUniform1f(postProgram.uniform("uMotionBlurAmount"), blurAmt)
        GLES30.glUniform1f(postProgram.uniform("uCollisionFlash"), pc.lastCollisionImpulse)
        GLES30.glUniform1f(postProgram.uniform("uTime"), elapsedTime)
        GLES30.glUniform1f(postProgram.uniform("uBloomEnabled"), if (desiredSettings.bloomEnabled) 1.0f else 0.0f)
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun setMat(
        br: Float, bg: Float, bb: Float,
        metallic: Float, roughness: Float,
        clearCoat: Float, ccRough: Float,
        er: Float, eg: Float, eb: Float, eStrength: Float,
        mode: Int
    ) {
        GLES30.glUniform3f(uPbrBaseColor, br, bg, bb)
        GLES30.glUniform1f(uPbrMetallic, metallic)
        GLES30.glUniform1f(uPbrRoughness, roughness)
        GLES30.glUniform1f(uPbrClearCoat, clearCoat)
        GLES30.glUniform1f(uPbrClearCoatRough, ccRough)
        GLES30.glUniform3f(uPbrEmissiveColor, er, eg, eb)
        GLES30.glUniform1f(uPbrEmissiveStrength, eStrength)
        GLES30.glUniform1i(uPbrMatMode, mode)
    }

    fun getHardwareInfo(): String = gpuRendererName
    fun isRayTracingHardwareReady(): Boolean = supportsHybridRayTrace
}
