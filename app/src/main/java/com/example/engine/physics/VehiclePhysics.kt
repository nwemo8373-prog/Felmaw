package com.example.engine.physics

import com.example.data.CarSpec
import com.example.engine.math.Vec3
import com.example.engine.math.clamp
import com.example.engine.math.lerp
import com.example.engine.math.wrapAngle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin 3D Vehicle Physics & 4-Corner Suspension Rig simulation.
 *
 * Right-handed coordinate convention (matching OpenGL ES 3.0 Camera looking +Z):
 *   - forward(yaw) = (sin(yaw), 0, cos(yaw))
 *   - screenLeft(yaw) = (cos(yaw), 0, -sin(yaw))
 *   - steerInput = -1f (LEFT)  => yaw INCREASES  => car turns toward +X (SCREEN LEFT!)
 *   - steerInput = +1f (RIGHT) => yaw DECREASES => car turns toward -X (SCREEN RIGHT!)
 */
class CarPhysicsState(
    val spec: CarSpec,
    var pos: Vec3 = Vec3(),
    var yaw: Float = 0f
) {
    var velX: Float = 0f
    var velZ: Float = 0f
    var speedMs: Float = 0f // signed forward speed (m/s)
    var lateralSpeedMs: Float = 0f
    var slipAngleDeg: Float = 0f

    var steerAngle: Float = 0f      // smoothed visual front wheel steer (-1..1 * max)
    var steeringWheelRad: Float = 0f // cockpit steering wheel rotation
    var wheelSpinRad: Float = 0f    // angular spin of tires
    var gear: Int = 1
    var rpmRatio: Float = 0.14f

    var nitro: Float = 1.0f         // 0..1
    var nitroActive: Boolean = false
    var isBraking: Boolean = false
    var isDrifting: Boolean = false
    var handbrakeActive: Boolean = false

    // 4-Corner Spring-Damper Suspension Rig state
    var pitchRad: Float = 0f        // squat (accel) / dive (brake)
    var rollRad: Float = 0f         // cornering body roll
    var heaveY: Float = 0f          // vertical bounce
    var heaveVel: Float = 0f
    // Individual wheel vertical offsets (FL, FR, RL, RR)
    val wheelCompression = FloatArray(4)

    // Track progress & collision telemetry
    var trackSampleIdx: Int = 0
    var lateralOffset: Float = 0f
    var totalDistanceMeters: Float = 0f
    var lap: Int = 1
    var lapProgress: Float = 0f
    var lastCollisionImpulse: Float = 0f
    var finished: Boolean = false
    var finishTimeSec: Float = 0f
    var topSpeedKmh: Float = 0f

    val speedKmh: Float
        get() = abs(sqrt(velX * velX + velZ * velZ) * 3.6f)

    val forwardVec: Vec3
        get() = Vec3(sin(yaw), 0f, cos(yaw))

    val leftVec: Vec3
        get() = Vec3(cos(yaw), 0f, -sin(yaw))

    fun reset(startPos: Vec3, startYaw: Float, sampleIdx: Int = 0) {
        pos = startPos
        yaw = startYaw
        velX = 0f; velZ = 0f; speedMs = 0f; lateralSpeedMs = 0f; slipAngleDeg = 0f
        steerAngle = 0f; steeringWheelRad = 0f; wheelSpinRad = 0f
        gear = 1; rpmRatio = 0.14f
        nitro = 1.0f; nitroActive = false; isBraking = false; isDrifting = false; handbrakeActive = false
        pitchRad = 0f; rollRad = 0f; heaveY = 0f; heaveVel = 0f
        wheelCompression.fill(0f)
        trackSampleIdx = sampleIdx
        lateralOffset = 0f
        totalDistanceMeters = 0f
        lap = 1
        lapProgress = 0f
        lastCollisionImpulse = 0f
        finished = false
        finishTimeSec = 0f
        topSpeedKmh = 0f
    }
}

object VehiclePhysics {

    private const val MAX_WHEEL_STEER_RAD = 0.56f
    private val GEAR_MAX_SPEEDS = floatArrayOf(13f, 24f, 38f, 54f, 74f, 110f) // m/s thresholds

    fun step(
        car: CarPhysicsState,
        input: ControlSnapshot,
        dtRaw: Float,
        groundY: Float,
        sensitivity: Float = 1.0f,
        bumpSignal: Float = 0f
    ) {
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        car.lastCollisionImpulse = max(0f, car.lastCollisionImpulse - dt * 4.5f)

        val fwd = car.forwardVec
        val left = car.leftVec

        // Decompose velocity into car local frame
        var vForward = velDot(car.velX, car.velZ, fwd.x, fwd.z)
        var vLeft = velDot(car.velX, car.velZ, left.x, left.z)

        // Smooth visual front wheel steer & cockpit steering wheel
        val targetSteer = input.steer.coerceIn(-1f, 1f) * sensitivity.coerceIn(0.5f, 1.6f)
        val clampedSteer = clamp(targetSteer, -1f, 1f)
        car.steerAngle = lerp(car.steerAngle, -clampedSteer * MAX_WHEEL_STEER_RAD, clamp(dt * 10.5f, 0f, 1f))
        car.steeringWheelRad = lerp(car.steeringWheelRad, clampedSteer * 1.38f, clamp(dt * 12f, 0f, 1f))

        // Nitro Boost System
        val canNitro = input.nitro && car.nitro > 0.02f && (input.throttle > 0.1f || vForward > 6f)
        car.nitroActive = canNitro
        if (canNitro) {
            car.nitro = (car.nitro - dt * 0.24f).coerceAtLeast(0f)
        } else {
            // Passive trickle recharge + bonus recharge while drifting
            val regen = if (car.isDrifting) 0.16f else 0.025f
            car.nitro = (car.nitro + dt * regen).coerceAtMost(1f)
        }

        // Longitudinal Acceleration, Braking, Reverse & Drag
        val maxSpeedMs = (car.spec.maxSpeedKmh / 3.6f) * if (canNitro) (1.20f + 0.10f * car.spec.nitroPower) else 1.0f
        val engineAccel = (14.5f + car.spec.acceleration * 13.5f) * if (canNitro) (1.55f + 0.3f * car.spec.nitroPower) else 1.0f
        val brakeDecel = 29.0f

        car.handbrakeActive = input.handbrake
        car.isBraking = input.brake > 0.1f && vForward > 1.5f

        var longAccel = 0f
        if (input.throttle > 0.01f) {
            // Realistic torque falloff near top speed
            val speedFactor = (1f - (abs(vForward) / maxSpeedMs) * 0.62f).coerceIn(0.18f, 1f)
            longAccel += input.throttle * engineAccel * speedFactor
        }
        if (input.brake > 0.01f) {
            if (vForward > 1.2f) {
                longAccel -= input.brake * brakeDecel
            } else {
                // Reverse gear
                longAccel -= input.brake * 12.0f
            }
        }
        if (input.handbrake) {
            longAccel -= vForward.coerceIn(-1f, 1f) * 8.0f
        }

        // Aerodynamic drag & rolling resistance
        val drag = 0.0046f * vForward * abs(vForward) + 0.36f * vForward
        vForward += (longAccel - drag) * dt
        vForward = clamp(vForward, -22f, maxSpeedMs)

        // Steering Yaw Rate (correct sign: steer LEFT = -1 => +yaw => turns toward +X = SCREEN LEFT!)
        val speedFactorTurn = (abs(vForward) / 14f).coerceIn(0f, 1f) * (1f - (abs(vForward) / 115f) * 0.38f).coerceIn(0.42f, 1f)
        val reverseFlip = if (vForward < -0.5f) -1f else 1f
        val baseTurnRate = 1.65f + car.spec.handling * 0.72f
        val driftTurnBoost = if (input.handbrake) 1.52f else 1.0f
        val yawRate = -clampedSteer * baseTurnRate * driftTurnBoost * speedFactorTurn * reverseFlip
        car.yaw = wrapAngle(car.yaw + yawRate * dt)

        // Lateral Grip vs Drift Physics
        val lateralGrip = when {
            input.handbrake -> 1.45f + (1f - car.spec.driftControl) * 0.5f
            abs(clampedSteer) > 0.5f && abs(vForward) > 22f -> 5.4f + car.spec.handling * 2.2f
            else -> 8.2f + car.spec.handling * 2.8f
        }
        // Cornering induces lateral slip proportional to speed * steer
        if (input.handbrake && abs(vForward) > 8f) {
            vLeft += clampedSteer * abs(vForward) * 0.06f * dt * 8f
        }
        vLeft *= kotlin.math.exp(-lateralGrip * dt)

        // Recompose world velocity using new orientation
        val newFwd = car.forwardVec
        val newLeft = car.leftVec
        car.velX = newFwd.x * vForward + newLeft.x * vLeft
        car.velZ = newFwd.z * vForward + newLeft.z * vLeft

        // Integrate position
        val dx = car.velX * dt
        val dz = car.velZ * dt
        car.pos = Vec3(car.pos.x + dx, groundY, car.pos.z + dz)

        car.speedMs = vForward
        car.lateralSpeedMs = vLeft

        val absSpeed = abs(vForward)
        car.slipAngleDeg = if (absSpeed > 4f) {
            Math.toDegrees(kotlin.math.atan2(abs(vLeft).toDouble(), absSpeed.toDouble())).toFloat()
        } else 0f

        car.isDrifting = absSpeed > 11f && (car.slipAngleDeg > 8.5f || (input.handbrake && abs(clampedSteer) > 0.1f))

        // Spin wheels correctly according to ground velocity / wheel radius
        car.wheelSpinRad += (vForward / car.spec.wheelRadius) * dt

        // Automatic 6-speed gearbox & RPM needle calculation
        var g = 1
        for (idx in GEAR_MAX_SPEEDS.indices) {
            if (absSpeed > GEAR_MAX_SPEEDS[idx] && g < 6) g++
        }
        car.gear = g
        val prevCap = if (g == 1) 0f else GEAR_MAX_SPEEDS[g - 2]
        val curCap = GEAR_MAX_SPEEDS[g - 1]
        val rawRpm = ((absSpeed - prevCap) / max(1f, curCap - prevCap)).coerceIn(0f, 1f)
        car.rpmRatio = lerp(car.rpmRatio, (0.16f + rawRpm * 0.84f).coerceIn(0.14f, 1f), clamp(dt * 12f, 0f, 1f))

        // 4-Corner Suspension Rig kinematics (Squat, Dive, Roll, Road Bumps)
        val targetPitch = when {
            car.isBraking -> 0.048f // nose dives forward
            input.throttle > 0.2f && canNitro -> -0.044f // rear squats hard on nitro!
            input.throttle > 0.2f -> -0.026f
            else -> 0f
        }
        val targetRoll = clamp(clampedSteer * (absSpeed / 40f).coerceIn(0f, 1f) * 0.068f, -0.075f, 0.075f)
        car.pitchRad = lerp(car.pitchRad, targetPitch, clamp(dt * 8.5f, 0f, 1f))
        car.rollRad = lerp(car.rollRad, targetRoll, clamp(dt * 9.0f, 0f, 1f))

        // Vertical heave spring-damper
        val springForce = -car.heaveY * 42f - car.heaveVel * 8.5f + bumpSignal * 16f
        car.heaveVel += springForce * dt
        car.heaveY = clamp(car.heaveY + car.heaveVel * dt, -0.10f, 0.10f)

        // Wheel compression [FL, FR, RL, RR] (positive = compressed up into wheel arch)
        val dive = car.pitchRad * 1.1f
        val roll = car.rollRad * 1.1f
        car.wheelCompression[0] = clamp(car.heaveY + dive - roll, -0.09f, 0.09f)
        car.wheelCompression[1] = clamp(car.heaveY + dive + roll, -0.09f, 0.09f)
        car.wheelCompression[2] = clamp(car.heaveY - dive - roll, -0.09f, 0.09f)
        car.wheelCompression[3] = clamp(car.heaveY - dive + roll, -0.09f, 0.09f)

        // Track top speed metric
        val kmh = car.speedKmh
        if (kmh > car.topSpeedKmh) car.topSpeedKmh = kmh
    }

    /**
     * Elastic collision response between two cars (prevents pass-through!)
     * Returns true if collision occurred.
     */
    fun resolveCarCollision(a: CarPhysicsState, b: CarPhysicsState): Boolean {
        val dx = a.pos.x - b.pos.x
        val dz = a.pos.z - b.pos.z
        val distSq = dx * dx + dz * dz
        val minDist = 2.35f
        if (distSq >= minDist * minDist || distSq < 1e-6f) return false

        val dist = sqrt(distSq)
        val nx = dx / dist
        val nz = dz / dist
        val overlap = (minDist - dist) * 0.55f

        a.pos = Vec3(a.pos.x + nx * overlap, a.pos.y, a.pos.z + nz * overlap)
        b.pos = Vec3(b.pos.x - nx * overlap, b.pos.y, b.pos.z - nz * overlap)

        val rvx = a.velX - b.velX
        val rvz = a.velZ - b.velZ
        val relNormal = rvx * nx + rvz * nz
        if (relNormal < 0f) {
            val impulse = -relNormal * 0.65f
            a.velX += nx * impulse
            a.velZ += nz * impulse
            b.velX -= nx * impulse
            b.velZ -= nz * impulse
            a.lastCollisionImpulse = clamp(impulse / 12f, 0.18f, 1.0f)
            b.lastCollisionImpulse = clamp(impulse / 12f, 0.18f, 1.0f)
        }
        return true
    }

    /**
     * Guardrail / wall collision clamp along track boundaries
     */
    fun resolveGuardrail(car: CarPhysicsState, halfTrackUsable: Float, trackLeft: Vec3, trackCenter: Vec3): Boolean {
        val offset = Vec3(car.pos.x - trackCenter.x, 0f, car.pos.z - trackCenter.z).dot(trackLeft)
        val absOff = abs(offset)
        if (absOff <= halfTrackUsable) return false

        val sign = if (offset >= 0f) 1f else -1f
        val push = (absOff - halfTrackUsable)
        car.pos = Vec3(
            car.pos.x - trackLeft.x * sign * push,
            car.pos.y,
            car.pos.z - trackLeft.z * sign * push
        )
        // Bounce velocity slightly back inside & scrub speed realistically
        val vn = car.velX * (trackLeft.x * sign) + car.velZ * (trackLeft.z * sign)
        if (vn > 0f) {
            car.velX = (car.velX - trackLeft.x * sign * vn * 1.38f) * 0.84f
            car.velZ = (car.velZ - trackLeft.z * sign * vn * 1.38f) * 0.84f
            car.lastCollisionImpulse = clamp(vn / 14f, 0.22f, 1.0f)
        }
        return true
    }

    private fun velDot(vx: Float, vz: Float, dx: Float, dz: Float): Float = vx * dx + vz * dz
}
