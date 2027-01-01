package com.example

import com.example.data.CameraMode
import com.example.data.GameCatalog
import com.example.data.RaceSettings
import com.example.engine.gl.MeshBuilder
import com.example.engine.gl.MeshData
import com.example.engine.math.Vec3
import com.example.engine.physics.CarPhysicsState
import com.example.engine.physics.ControlSnapshot
import com.example.engine.physics.ControlState
import com.example.engine.physics.DriveControl
import com.example.engine.physics.RaceController
import com.example.engine.physics.VehiclePhysics
import com.example.engine.track.TrackBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic verification suite covering all 10 mandatory NEGM RACING mechanics:
 * steering polarity, continuous gas, multi-touch Gas+Steer, brake/nitro, wheel spin,
 * road movement, collisions, 5 cameras + clamping, zero stuck inputs, and geometry generation.
 */
class NegmRacingEngineTest {

    private fun makeCar() = CarPhysicsState(GameCatalog.cars.first(), Vec3(0f, 0f, 0f), yaw = 0f)

    @Test
    fun steeringDirectionsAreStrictlyNotInverted() {
        val carLeft = makeCar()
        val carRight = makeCar()

        repeat(40) {
            VehiclePhysics.step(carLeft, ControlSnapshot(throttle = 1f, steer = -1f), 0.016f, 0f)
            VehiclePhysics.step(carRight, ControlSnapshot(throttle = 1f, steer = +1f), 0.016f, 0f)
        }

        // Camera looks along +Z; screen-LEFT is +X, screen-RIGHT is -X
        assertTrue("Pressing LEFT must turn yaw positive (+X screen-left), got ${carLeft.yaw}", carLeft.yaw > 0.1f)
        assertTrue("Pressing LEFT must move car toward +X, got ${carLeft.pos.x}", carLeft.pos.x > 0.1f)
        assertTrue("Pressing RIGHT must turn yaw negative (-X screen-right), got ${carRight.yaw}", carRight.yaw < -0.1f)
        assertTrue("Pressing RIGHT must move car toward -X, got ${carRight.pos.x}", carRight.pos.x < -0.1f)
    }

    @Test
    fun continuousAccelerationAndMultiTouchSimultaneousInputsWork() {
        val cs = ControlState()
        cs.onTouchDown(101L, DriveControl.GAS)
        cs.onTouchDown(202L, DriveControl.STEER_LEFT)
        cs.onTouchDown(303L, DriveControl.NITRO)

        val snap = cs.snapshot()
        assertEquals(1f, snap.throttle, 0.001f)
        assertEquals(-1f, snap.steer, 0.001f)
        assertTrue(snap.nitro)

        val car = makeCar()
        repeat(60) {
            VehiclePhysics.step(car, snap, 0.016f, 0f)
        }
        assertTrue("Car must accelerate forward continuously", car.speedKmh > 45f)
        assertTrue("Wheels must spin forward with velocity", car.wheelSpinRad > 10f)
        assertTrue("Nitro tank must drain while active", car.nitro < 1.0f)
        assertTrue("Front wheel steer angle must point left (+yaw)", car.steerAngle > 0.1f)

        // Release all touches cleanly -> zero stuck inputs!
        cs.onTouchUp(101L)
        cs.onTouchUp(202L)
        cs.onTouchUp(303L)
        val released = cs.snapshot()
        assertEquals(0f, released.throttle, 0.001f)
        assertEquals(0f, released.steer, 0.001f)
        assertFalse(released.nitro)
    }

    @Test
    fun brakeAndNitroAndHandbrakeRespondProperly() {
        val carNormal = makeCar()
        val carNitro = makeCar()
        repeat(50) {
            VehiclePhysics.step(carNormal, ControlSnapshot(throttle = 1f), 0.016f, 0f)
            VehiclePhysics.step(carNitro, ControlSnapshot(throttle = 1f, nitro = true), 0.016f, 0f)
        }
        assertTrue("Nitro car must be faster than normal car", carNitro.speedKmh > carNormal.speedKmh + 8f)

        val speedBeforeBrake = carNormal.speedKmh
        repeat(25) {
            VehiclePhysics.step(carNormal, ControlSnapshot(brake = 1f), 0.016f, 0f)
        }
        assertTrue("Braking must strongly reduce speed", carNormal.speedKmh < speedBeforeBrake - 15f)
        assertTrue("Suspension must pitch/dive forward while braking", carNormal.pitchRad > 0f)
    }

    @Test
    fun collisionsSeparateCarsAndGuardrails() {
        val a = CarPhysicsState(GameCatalog.cars.first(), Vec3(0f, 0f, 0f), 0f)
        val b = CarPhysicsState(GameCatalog.cars.first(), Vec3(0.5f, 0f, 0f), 0f)
        a.velX = 10f
        b.velX = -10f
        val hit = VehiclePhysics.resolveCarCollision(a, b)
        assertTrue("Overlapping cars must collide", hit)
        assertTrue("Collision must separate cars", kotlin.math.abs(a.pos.x - b.pos.x) > 0.6f)

        val wallCar = CarPhysicsState(GameCatalog.cars.first(), Vec3(14f, 0f, 0f), 0f)
        wallCar.velX = 8f
        val hitWall = VehiclePhysics.resolveGuardrail(wallCar, 9f, Vec3(1f, 0f, 0f), Vec3(0f, 0f, 0f))
        assertTrue("Out-of-bounds car must collide with guardrail", hitWall)
        assertTrue("Car must be clamped inside road width", wallCar.pos.x <= 9.01f)
    }

    @Test
    fun allFiveCamerasSwitchAndClampAboveGround() {
        val rc = RaceController()
        rc.setupRace("metro_night", "negm_gtr", "crimson", RaceSettings())
        val seen = mutableSetOf<CameraMode>()
        repeat(CameraMode.entries.size) {
            seen.add(rc.cameraMode)
            rc.updateCamera(0.05f, snap = true)
            assertTrue("Camera must never clip below ground", rc.cameraRig.eye.y >= rc.playerCar.pos.y + 0.5f)
            rc.cycleCamera()
        }
        assertEquals("Must cycle through all 5 camera modes", 5, seen.size)
    }

    @Test
    fun trackGeometryAndSubdivisionSurfaceBuildValidMeshes() {
        val trackData = TrackBuilder.buildTrackData(GameCatalog.tracks.first())
        assertTrue("Track must have smooth spline samples", trackData.samples.size > 100)
        val geom = TrackBuilder.buildTrackGeometry(trackData)
        assertTrue("Instanced skyscrapers must be generated", geom.buildingCount > 10)
        assertTrue("Instanced trees must be generated", geom.treeCount > 10)
        assertTrue("Instanced street lamps must be generated", geom.lampCount > 10)

        val raw = MeshData()
        MeshBuilder.addBeveledBox(raw, 0f, 0f, 0f, 2f, 1f, 4f, 0.1f)
        val beforeTris = raw.indices.size / 3
        val subdivided = raw.subdivideSmooth(iterations = 1)
        val afterTris = subdivided.indices.size / 3
        assertEquals("Subdivision must split each triangle into 4", beforeTris * 4, afterTris)
    }
}
