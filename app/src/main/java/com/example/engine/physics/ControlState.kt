package com.example.engine.physics

/**
 * Pure Kotlin unified input state handling multi-touch pointer IDs + held keyboard codes.
 * Guarantees:
 *  - ZERO stuck buttons when focus is lost, paused, or pointer is cancelled.
 *  - Simultaneous Gas + Steer + Nitro + Handbrake (true multi-touch).
 *  - Strictly non-inverted mapping: steerLeft => -1f, steerRight => +1f.
 */
enum class DriveControl {
    STEER_LEFT,
    STEER_RIGHT,
    GAS,
    BRAKE,
    HANDBRAKE,
    NITRO
}

data class ControlSnapshot(
    val throttle: Float = 0f,
    val brake: Float = 0f,
    val steer: Float = 0f, // -1f = LEFT, +1f = RIGHT
    val handbrake: Boolean = false,
    val nitro: Boolean = false
)

class ControlState {
    private val touchPointers = HashMap<Long, DriveControl>()
    private val heldKeys = HashSet<Int>()

    @Synchronized
    fun onTouchDown(pointerId: Long, control: DriveControl) {
        touchPointers[pointerId] = control
    }

    @Synchronized
    fun onTouchUp(pointerId: Long) {
        touchPointers.remove(pointerId)
    }

    @Synchronized
    fun clearTouches() {
        touchPointers.clear()
    }

    @Synchronized
    fun onKeyDown(keyCode: Int, control: DriveControl) {
        heldKeys.add(keyCode)
        keyMapping[keyCode] = control
    }

    @Synchronized
    fun onKeyUp(keyCode: Int) {
        heldKeys.remove(keyCode)
    }

    @Synchronized
    fun resetAll() {
        touchPointers.clear()
        heldKeys.clear()
    }

    private val keyMapping = HashMap<Int, DriveControl>()

    @Synchronized
    fun isControlActive(control: DriveControl): Boolean {
        if (touchPointers.values.contains(control)) return true
        for (code in heldKeys) {
            if (keyMapping[code] == control) return true
        }
        return false
    }

    @Synchronized
    fun snapshot(): ControlSnapshot {
        val left = isControlActive(DriveControl.STEER_LEFT)
        val right = isControlActive(DriveControl.STEER_RIGHT)
        val steer = when {
            left && !right -> -1f
            right && !left -> +1f
            else -> 0f
        }
        return ControlSnapshot(
            throttle = if (isControlActive(DriveControl.GAS)) 1f else 0f,
            brake = if (isControlActive(DriveControl.BRAKE)) 1f else 0f,
            steer = steer,
            handbrake = isControlActive(DriveControl.HANDBRAKE),
            nitro = isControlActive(DriveControl.NITRO)
        )
    }
}
