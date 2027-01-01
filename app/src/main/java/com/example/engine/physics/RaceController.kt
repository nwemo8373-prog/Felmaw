package com.example.engine.physics

import com.example.data.CameraMode
import com.example.data.CarResultEntry
import com.example.data.CarSpec
import com.example.data.GameCatalog
import com.example.data.PaintPreset
import com.example.data.RaceHudSnapshot
import com.example.data.RacePhase
import com.example.data.RaceSettings
import com.example.engine.math.Vec3
import com.example.engine.math.clamp
import com.example.engine.math.lerp
import com.example.engine.math.wrapAngle
import com.example.engine.track.TrackBuilder
import com.example.engine.track.TrackData
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

data class AiRacer(
    val name: String,
    val paint: PaintPreset,
    val car: CarPhysicsState,
    val targetLaneOffset: Float,
    val baseSkill: Float
)

data class TrafficCar(
    val pos: Vec3,
    val yaw: Float,
    val trackDist: Float,
    val laneOffset: Float,
    val speedMs: Float,
    val colorR: Float,
    val colorG: Float,
    val colorB: Float
)

data class CameraRigState(
    var eye: Vec3 = Vec3(0f, 3f, -8f),
    var target: Vec3 = Vec3(0f, 1f, 2f),
    var fovDeg: Float = 62f
)

/**
 * Pure Kotlin racing simulation controller (shared cleanly between GL renderer, ViewModel, and Robolectric tests).
 */
class RaceController {
    val controlState = ControlState()

    lateinit var track: TrackData
        private set
    lateinit var playerCar: CarPhysicsState
        private set
    val aiRacers = mutableListOf<AiRacer>()
    val trafficCars = mutableListOf<TrafficCar>()
    val cameraRig = CameraRigState()

    var settings: RaceSettings = RaceSettings()
    var cameraMode: CameraMode = CameraMode.CHASE
        private set
    var phase: RacePhase = RacePhase.COUNTDOWN
        private set
    var raceTimeSec: Float = 0f
        private set
    private var countdownTimer: Float = 3.2f
    private var cinematicAngle: Float = 0f

    // Scoring
    var currentDriftCombo: Float = 0f
    var totalDriftScore: Int = 0
    var driftExitTimer: Float = 0f
    var wrongWay: Boolean = false
    var pointsEarned: Int = 0
    private var results: List<CarResultEntry> = emptyList()
    private var lastPlayerSampleFrac: Float = 0f

    // Events consumed by GL Renderer for particles/sparks/skid marks
    @Volatile
    var sparkEventPos: Vec3? = null
    @Volatile
    var collisionCallback: ((Float) -> Unit)? = null
    @Volatile
    var onRaceFinished: ((points: Int, timeSec: Float, rank: Int) -> Unit)? = null

    private var playerSpec: CarSpec = GameCatalog.cars.first()
    private var playerPaint: PaintPreset = GameCatalog.paints.first()
    private var finishNotified = false

    fun setupRace(
        trackId: String,
        carId: String,
        paintId: String,
        raceSettings: RaceSettings
    ) {
        this.settings = raceSettings
        this.playerSpec = GameCatalog.carById(carId)
        this.playerPaint = GameCatalog.paintById(paintId)
        this.track = TrackBuilder.buildTrackData(GameCatalog.trackById(trackId))

        val startS = track.samples[0]
        val startYaw = atan2(startS.forward.x, startS.forward.z)

        // Starting grid: staggered 2x2
        val playerGridPos = startS.pos - startS.forward * 6.0f + startS.left * 2.8f
        playerCar = CarPhysicsState(playerSpec, playerGridPos, startYaw)
        playerCar.reset(playerGridPos, startYaw, 0)

        aiRacers.clear()
        val aiProfiles = listOf(
            Triple("KHALID GT", GameCatalog.paints[2], GameCatalog.cars[1]),
            Triple("OMAR V12", GameCatalog.paints[4], GameCatalog.cars[2]),
            Triple("RAYAN APEX", GameCatalog.paints[3], GameCatalog.cars[0])
        )
        val gridOffsets = listOf(
            Pair(0.0f, -2.8f),
            Pair(6.0f, 2.8f),
            Pair(6.0f, -2.8f)
        )
        aiProfiles.forEachIndexed { idx, (name, paint, spec) ->
            val (distBack, lane) = gridOffsets[idx]
            val p = startS.pos - startS.forward * distBack + startS.left * lane
            val state = CarPhysicsState(spec, p, startYaw)
            state.reset(p, startYaw, 0)
            aiRacers.add(AiRacer(name, paint, state, lane, 0.88f + idx * 0.045f))
        }

        // Ambient living city traffic cars moving smoothly along track lanes
        trafficCars.clear()
        val trafficCount = 6
        val trafficColors = listOf(
            Triple(0.75f, 0.78f, 0.82f),
            Triple(0.18f, 0.34f, 0.62f),
            Triple(0.58f, 0.16f, 0.18f),
            Triple(0.22f, 0.24f, 0.28f),
            Triple(0.84f, 0.72f, 0.25f),
            Triple(0.15f, 0.50f, 0.44f)
        )
        for (i in 0 until trafficCount) {
            val d = track.totalLength * (0.14f + i * 0.13f)
            val s = track.sampleAtDistance(d)
            val lane = if (i % 2 == 0) 5.2f else -5.2f
            val p = s.pos + s.left * lane
            val c = trafficColors[i % trafficColors.size]
            trafficCars.add(
                TrafficCar(
                    pos = p,
                    yaw = atan2(s.forward.x, s.forward.z),
                    trackDist = d,
                    laneOffset = lane,
                    speedMs = 13f + (i % 3) * 3.5f,
                    colorR = c.first,
                    colorG = c.second,
                    colorB = c.third
                )
            )
        }

        phase = RacePhase.COUNTDOWN
        countdownTimer = 3.1f
        raceTimeSec = 0f
        currentDriftCombo = 0f
        totalDriftScore = 0
        driftExitTimer = 0f
        wrongWay = false
        pointsEarned = 0
        results = emptyList()
        finishNotified = false
        lastPlayerSampleFrac = 0f
        controlState.resetAll()

        // Snap camera immediately behind player car on race start
        updateCamera(1f, snap = true)
    }

    fun setPaused(paused: Boolean) {
        if (paused && (phase == RacePhase.RACING || phase == RacePhase.COUNTDOWN)) {
            phase = RacePhase.PAUSED
            controlState.resetAll()
        } else if (!paused && phase == RacePhase.PAUSED) {
            phase = if (countdownTimer > 0f) RacePhase.COUNTDOWN else RacePhase.RACING
        }
    }

    fun cycleCamera(): CameraMode {
        cameraMode = cameraMode.next()
        updateCamera(0.1f, snap = true)
        return cameraMode
    }

    fun setCameraMode(mode: CameraMode) {
        cameraMode = mode
        updateCamera(0.1f, snap = true)
    }

    fun update(dtRaw: Float) {
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        if (!::track.isInitialized || !::playerCar.isInitialized) return
        if (phase == RacePhase.PAUSED) return

        cinematicAngle += dt * 0.45f

        if (phase == RacePhase.COUNTDOWN) {
            countdownTimer -= dt
            if (countdownTimer <= 0f) {
                phase = RacePhase.RACING
                countdownTimer = 0f
            }
            // Allow gentle revving/camera orbit anticipation during countdown
            val snap = controlState.snapshot()
            playerCar.rpmRatio = lerp(playerCar.rpmRatio, if (snap.throttle > 0.1f) 0.78f else 0.18f, clamp(dt * 8f, 0f, 1f))
            updateCamera(dt, snap = false)
            return
        }

        // Advance race timer while racing
        if (phase == RacePhase.RACING) {
            raceTimeSec += dt
        }

        // Update player car
        val playerInput = if (phase == RacePhase.RACING) {
            controlState.snapshot()
        } else {
            ControlSnapshot(throttle = 0f, brake = 0.35f, steer = 0f)
        }
        val prevSample = track.samples[playerCar.trackSampleIdx]
        val bump = if (kotlin.math.abs(playerCar.lateralOffset) > track.spec.roadWidth * 0.46f) {
            sin(playerCar.totalDistanceMeters * 4.5f) * 0.38f
        } else 0f

        VehiclePhysics.step(playerCar, playerInput, dt, prevSample.pos.y, settings.steeringSensitivity, bump)

        // Snap player Y smoothly to spline elevation
        val (pIdx, pLat) = track.findNearest(playerCar.pos, playerCar.trackSampleIdx)
        val pSample = track.samples[pIdx]
        playerCar.pos = Vec3(playerCar.pos.x, pSample.pos.y, playerCar.pos.z)
        playerCar.trackSampleIdx = pIdx
        playerCar.lateralOffset = pLat

        // Guardrail collision check
        val halfUsable = track.spec.roadWidth * 0.5f + 0.35f
        if (VehiclePhysics.resolveGuardrail(playerCar, halfUsable, pSample.left, pSample.pos)) {
            sparkEventPos = playerCar.pos + Vec3(0f, 0.5f, 0f)
            collisionCallback?.invoke(playerCar.lastCollisionImpulse)
        }

        // Track lap & distance progression
        val prevFrac = lastPlayerSampleFrac
        val curFrac = pSample.fraction
        if (prevFrac > 0.85f && curFrac < 0.15f) {
            playerCar.lap++
            if (playerCar.lap > settings.laps && !playerCar.finished && phase == RacePhase.RACING) {
                playerCar.finished = true
                playerCar.finishTimeSec = raceTimeSec
                finishRace()
            }
        }
        lastPlayerSampleFrac = curFrac
        playerCar.lapProgress = (playerCar.lap - 1) + curFrac
        playerCar.totalDistanceMeters += max(0f, playerCar.speedMs) * dt

        // Wrong way detection
        wrongWay = playerCar.speedKmh > 18f && playerCar.forwardVec.dot(pSample.forward) < -0.35f

        // Drift combo scoring
        if (playerCar.isDrifting && phase == RacePhase.RACING) {
            val gain = (playerCar.speedKmh * 0.55f + playerCar.slipAngleDeg * 2.1f) * dt * 2.2f
            currentDriftCombo += gain
            driftExitTimer = 1.15f
        } else if (currentDriftCombo > 0f) {
            driftExitTimer -= dt
            if (driftExitTimer <= 0f) {
                totalDriftScore += currentDriftCombo.toInt()
                currentDriftCombo = 0f
            }
        }

        // Update AI opponent racers following track spline with steering lookahead
        aiRacers.forEach { ai ->
            val lookDist = track.samples[ai.car.trackSampleIdx].distance + 18f
            val lookS = track.sampleAtDistance(lookDist)
            val targetPos = lookS.pos + lookS.left * ai.targetLaneOffset
            val desiredYaw = atan2(targetPos.x - ai.car.pos.x, targetPos.z - ai.car.pos.z)
            val angleDiff = wrapAngle(desiredYaw - ai.car.yaw)
            // Note our right-handed sign: positive angleDiff means target is LEFT => steerInput = -1!
            val steerCmd = clamp(-angleDiff * 2.2f, -1f, 1f)
            val cornerSlow = (1f - kotlin.math.abs(angleDiff) * 0.45f).coerceIn(0.65f, 1.0f)
            val pace = settings.difficulty.aiSpeedMultiplier * ai.baseSkill * cornerSlow
            val aiInput = ControlSnapshot(
                throttle = clamp(pace, 0.35f, 1.0f),
                brake = if (kotlin.math.abs(angleDiff) > 0.7f && ai.car.speedKmh > 120f) 0.5f else 0f,
                steer = steerCmd,
                handbrake = false,
                nitro = ai.car.nitro > 0.85f && kotlin.math.abs(angleDiff) < 0.14f
            )
            val prevAiSample = track.samples[ai.car.trackSampleIdx]
            VehiclePhysics.step(ai.car, aiInput, dt, prevAiSample.pos.y)
            val (aiIdx, aiLat) = track.findNearest(ai.car.pos, ai.car.trackSampleIdx)
            val aiSample = track.samples[aiIdx]
            ai.car.pos = Vec3(ai.car.pos.x, aiSample.pos.y, ai.car.pos.z)
            ai.car.trackSampleIdx = aiIdx
            ai.car.lateralOffset = aiLat
            VehiclePhysics.resolveGuardrail(ai.car, halfUsable, aiSample.left, aiSample.pos)

            val prevAiProg = ai.car.lapProgress % 1f
            if (prevAiProg > 0.85f && aiSample.fraction < 0.15f) ai.car.lap++
            ai.car.lapProgress = (ai.car.lap - 1) + aiSample.fraction
            if (ai.car.lap > settings.laps && !ai.car.finished) {
                ai.car.finished = true
                ai.car.finishTimeSec = raceTimeSec
            }

            // Player vs AI Collision
            if (VehiclePhysics.resolveCarCollision(playerCar, ai.car)) {
                sparkEventPos = (playerCar.pos + ai.car.pos) * 0.5f + Vec3(0f, 0.6f, 0f)
                collisionCallback?.invoke(playerCar.lastCollisionImpulse)
            }
        }

        // AI vs AI collisions
        for (i in 0 until aiRacers.size) {
            for (j in i + 1 until aiRacers.size) {
                VehiclePhysics.resolveCarCollision(aiRacers[i].car, aiRacers[j].car)
            }
        }

        // Ambient city traffic loop + collision with player
        for (i in trafficCars.indices) {
            val tc = trafficCars[i]
            val nextDist = (tc.trackDist + tc.speedMs * dt) % track.totalLength
            val ts = track.sampleAtDistance(nextDist)
            val np = ts.pos + ts.left * tc.laneOffset
            val nyaw = atan2(ts.forward.x, ts.forward.z)
            trafficCars[i] = tc.copy(pos = np, yaw = nyaw, trackDist = nextDist)

            // Check player bump vs city traffic
            val dx = playerCar.pos.x - np.x
            val dz = playerCar.pos.z - np.z
            if (dx * dx + dz * dz < 2.2f * 2.2f) {
                val dist = kotlin.math.sqrt(max(0.001f, dx * dx + dz * dz))
                val nx = dx / dist; val nz = dz / dist
                playerCar.pos = Vec3(playerCar.pos.x + nx * (2.25f - dist), playerCar.pos.y, playerCar.pos.z + nz * (2.25f - dist))
                playerCar.velX *= 0.72f
                playerCar.velZ *= 0.72f
                playerCar.lastCollisionImpulse = 0.85f
                sparkEventPos = playerCar.pos + Vec3(0f, 0.6f, 0f)
                collisionCallback?.invoke(0.85f)
            }
        }

        updateCamera(dt, snap = false)
    }

    private fun finishRace() {
        phase = RacePhase.FINISHED
        if (currentDriftCombo > 0f) {
            totalDriftScore += currentDriftCombo.toInt()
            currentDriftCombo = 0f
        }
        val entries = mutableListOf<Pair<CarResultEntry, Float>>()
        entries.add(CarResultEntry(playerSpec.name, true, 1, raceTimeSec, playerPaint.argb) to playerCar.lapProgress)
        aiRacers.forEach { ai ->
            val estTime = if (ai.car.finished) ai.car.finishTimeSec else raceTimeSec + (playerCar.lapProgress - ai.car.lapProgress).coerceAtLeast(0.05f) * 35f
            entries.add(CarResultEntry(ai.name, false, 1, estTime, ai.paint.argb) to ai.car.lapProgress)
        }
        val ranked = entries.sortedByDescending { it.second }.mapIndexed { idx, pair ->
            pair.first.copy(rank = idx + 1)
        }
        results = ranked
        val playerRank = ranked.find { it.isPlayer }?.rank ?: 1
        val rankBonus = when (playerRank) {
            1 -> 900
            2 -> 550
            3 -> 350
            else -> 180
        }
        pointsEarned = ((rankBonus + totalDriftScore / 3 + playerCar.topSpeedKmh.toInt()) * settings.difficulty.rewardMultiplier).toInt()

        if (!finishNotified) {
            finishNotified = true
            onRaceFinished?.invoke(pointsEarned, raceTimeSec, playerRank)
        }
    }

    /**
     * Smooth 5-camera rig with strict ground & tunnel collision clamping so camera NEVER clips!
     */
    fun updateCamera(dt: Float, snap: Boolean) {
        if (!::playerCar.isInitialized || !::track.isInitialized) return
        val fwd = playerCar.forwardVec
        val left = playerCar.leftVec
        val p = playerCar.pos
        val speedNorm = (playerCar.speedKmh / 290f).coerceIn(0f, 1.25f)

        val desiredEye: Vec3
        val desiredTarget: Vec3
        val desiredFov: Float

        when (cameraMode) {
            CameraMode.CHASE -> {
                desiredEye = p - fwd * (6.2f + speedNorm * 0.95f) + Vec3(0f, 2.35f + speedNorm * 0.2f, 0f)
                desiredTarget = p + fwd * 5.2f + Vec3(0f, 1.05f, 0f)
                desiredFov = 60f + speedNorm * 14f + if (playerCar.nitroActive) 8f else 0f
            }
            CameraMode.CLOSE -> {
                desiredEye = p - fwd * 4.15f + Vec3(0f, 1.48f, 0f)
                desiredTarget = p + fwd * 8.0f + Vec3(0f, 0.92f, 0f)
                desiredFov = 68f + speedNorm * 12f + if (playerCar.nitroActive) 9f else 0f
            }
            CameraMode.COCKPIT -> {
                // Inside driver cockpit looking over animated steering wheel & hood
                desiredEye = p + fwd * 0.14f + left * 0.34f + Vec3(0f, 1.04f + playerCar.heaveY * 0.6f, 0f)
                desiredTarget = p + fwd * 18.0f + left * 0.34f + Vec3(0f, 0.88f, 0f)
                desiredFov = 70f + speedNorm * 8f
            }
            CameraMode.SIDE -> {
                desiredEye = p + left * 4.9f - fwd * 0.6f + Vec3(0f, 1.45f, 0f)
                desiredTarget = p + fwd * 2.5f + Vec3(0f, 0.85f, 0f)
                desiredFov = 58f + speedNorm * 6f
            }
            CameraMode.CINEMATIC -> {
                val orbitR = 7.4f
                val ox = sin(cinematicAngle) * orbitR
                val oz = cos(cinematicAngle) * orbitR
                desiredEye = p + Vec3(ox, 2.65f + sin(cinematicAngle * 0.6f) * 0.55f, oz)
                desiredTarget = p + Vec3(0f, 0.95f, 0f)
                desiredFov = 54f
            }
        }

        // Strict ground & tunnel ceiling clamping so camera never goes inside buildings/ground!
        val sample = track.samples[playerCar.trackSampleIdx]
        val clampedY = if (sample.isTunnel) {
            desiredEye.y.coerceIn(p.y + 0.65f, p.y + 6.4f)
        } else {
            max(desiredEye.y, p.y + 0.62f)
        }
        var safeEye = Vec3(desiredEye.x, clampedY, desiredEye.z)

        // Keep side/cinematic camera pulled in slightly away from outer skyscraper walls
        if (cameraMode == CameraMode.SIDE || cameraMode == CameraMode.CINEMATIC) {
            val lat = Vec3(safeEye.x - sample.pos.x, 0f, safeEye.z - sample.pos.z).dot(sample.left)
            val maxCamLat = track.spec.roadWidth * 0.5f + if (sample.isTunnel) -0.4f else 2.2f
            if (kotlin.math.abs(lat) > maxCamLat) {
                val excess = kotlin.math.abs(lat) - maxCamLat
                val sgn = if (lat >= 0f) 1f else -1f
                safeEye = Vec3(safeEye.x - sample.left.x * sgn * excess, safeEye.y, safeEye.z - sample.left.z * sgn * excess)
            }
        }

        if (snap || cameraMode == CameraMode.COCKPIT) {
            cameraRig.eye = safeEye
            cameraRig.target = desiredTarget
            cameraRig.fovDeg = desiredFov
        } else {
            val follow = clamp(dt * 9.5f, 0f, 1f)
            cameraRig.eye = Vec3(
                lerp(cameraRig.eye.x, safeEye.x, follow),
                lerp(cameraRig.eye.y, safeEye.y, follow),
                lerp(cameraRig.eye.z, safeEye.z, follow)
            )
            cameraRig.target = Vec3(
                lerp(cameraRig.target.x, desiredTarget.x, clamp(dt * 12f, 0f, 1f)),
                lerp(cameraRig.target.y, desiredTarget.y, clamp(dt * 12f, 0f, 1f)),
                lerp(cameraRig.target.z, desiredTarget.z, clamp(dt * 12f, 0f, 1f))
            )
            cameraRig.fovDeg = lerp(cameraRig.fovDeg, desiredFov, clamp(dt * 6f, 0f, 1f))
        }
    }

    fun getPlayerRank(): Int {
        val pp = playerCar.lapProgress
        var rank = 1
        aiRacers.forEach { if (it.car.lapProgress > pp) rank++ }
        return rank
    }

    fun buildHudSnapshot(fps: Int, reflectionMode: String): RaceHudSnapshot {
        val dots = mutableListOf<Triple<Float, Float, Boolean>>()
        aiRacers.forEach { ai ->
            val (x, y) = track.toMinimap(ai.car.pos)
            dots.add(Triple(x, y, false))
        }
        val (px, py) = track.toMinimap(playerCar.pos)
        dots.add(Triple(px, py, true))

        return RaceHudSnapshot(
            phase = phase,
            countdownValue = kotlin.math.ceil(countdownTimer).toInt().coerceIn(0, 3),
            speedKmh = playerCar.speedKmh.toInt(),
            rpmRatio = playerCar.rpmRatio,
            gear = playerCar.gear,
            nitroRatio = playerCar.nitro,
            nitroActive = playerCar.nitroActive,
            isDrifting = playerCar.isDrifting,
            driftComboScore = currentDriftCombo.toInt(),
            totalDriftScore = totalDriftScore,
            lap = playerCar.lap.coerceAtMost(settings.laps),
            totalLaps = settings.laps,
            position = getPlayerRank(),
            totalCars = aiRacers.size + 1,
            distanceMeters = playerCar.totalDistanceMeters,
            raceTimeSec = raceTimeSec,
            wrongWay = wrongWay,
            cameraMode = cameraMode,
            topSpeedKmh = playerCar.topSpeedKmh.toInt(),
            collisionFlash = playerCar.lastCollisionImpulse,
            pointsEarned = pointsEarned,
            results = results,
            fps = fps,
            activeReflectionMode = reflectionMode,
            minimapPoints = track.minimapPoints,
            carDots = dots
        )
    }
}
