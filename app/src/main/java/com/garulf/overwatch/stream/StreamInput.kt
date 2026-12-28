package com.garulf.overwatch.stream

import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.roundToInt

const val A_FLAG = 0x1000
const val B_FLAG = 0x2000
const val X_FLAG = 0x4000
const val Y_FLAG = 0x8000
const val UP_FLAG = 0x0001
const val DOWN_FLAG = 0x0002
const val LEFT_FLAG = 0x0004
const val RIGHT_FLAG = 0x0008
const val LB_FLAG = 0x0100
const val RB_FLAG = 0x0200
const val PLAY_FLAG = 0x0010
const val BACK_FLAG = 0x0020
const val LS_CLK_FLAG = 0x0040
const val RS_CLK_FLAG = 0x0080
const val SPECIAL_FLAG = 0x0400

private const val MAX_CONTROLLERS = 4
private const val STICK_MAX = 0x7FFE
private const val TRIGGER_MAX = 0xFF
private const val DEADZONE = 0.07f
private const val DPAD_THRESHOLD = 0.5f
private const val SUPPORTED_BUTTONS = A_FLAG or B_FLAG or X_FLAG or Y_FLAG or UP_FLAG or DOWN_FLAG or LEFT_FLAG or
    RIGHT_FLAG or LB_FLAG or RB_FLAG or PLAY_FLAG or BACK_FLAG or LS_CLK_FLAG or RS_CLK_FLAG or SPECIAL_FLAG
private const val MENU_COMBO = PLAY_FLAG or BACK_FLAG
private const val LEAVE_COMBO = MENU_COMBO or LB_FLAG or RB_FLAG

private val GAMEPAD_BUTTONS = mapOf(
    KeyEvent.KEYCODE_BUTTON_A to A_FLAG,
    KeyEvent.KEYCODE_BUTTON_B to B_FLAG,
    KeyEvent.KEYCODE_BUTTON_X to X_FLAG,
    KeyEvent.KEYCODE_BUTTON_Y to Y_FLAG,
    KeyEvent.KEYCODE_BUTTON_L1 to LB_FLAG,
    KeyEvent.KEYCODE_BUTTON_R1 to RB_FLAG,
    KeyEvent.KEYCODE_BUTTON_THUMBL to LS_CLK_FLAG,
    KeyEvent.KEYCODE_BUTTON_THUMBR to RS_CLK_FLAG,
    KeyEvent.KEYCODE_BUTTON_START to PLAY_FLAG,
    KeyEvent.KEYCODE_MENU to PLAY_FLAG,
    KeyEvent.KEYCODE_BUTTON_SELECT to BACK_FLAG,
    KeyEvent.KEYCODE_BACK to BACK_FLAG,
    KeyEvent.KEYCODE_BUTTON_MODE to SPECIAL_FLAG,
    KeyEvent.KEYCODE_DPAD_UP to UP_FLAG,
    KeyEvent.KEYCODE_DPAD_DOWN to DOWN_FLAG,
    KeyEvent.KEYCODE_DPAD_LEFT to LEFT_FLAG,
    KeyEvent.KEYCODE_DPAD_RIGHT to RIGHT_FLAG,
)

private val REMOTE_BUTTONS = mapOf(
    KeyEvent.KEYCODE_DPAD_UP to UP_FLAG,
    KeyEvent.KEYCODE_DPAD_DOWN to DOWN_FLAG,
    KeyEvent.KEYCODE_DPAD_LEFT to LEFT_FLAG,
    KeyEvent.KEYCODE_DPAD_RIGHT to RIGHT_FLAG,
    KeyEvent.KEYCODE_DPAD_CENTER to A_FLAG,
    KeyEvent.KEYCODE_ENTER to A_FLAG,
    KeyEvent.KEYCODE_NUMPAD_ENTER to A_FLAG,
)

/** In GameStream's order, which counts from 1. */
private val MOUSE_BUTTONS = intArrayOf(
    MotionEvent.BUTTON_PRIMARY,
    MotionEvent.BUTTON_TERTIARY,
    MotionEvent.BUTTON_SECONDARY,
    MotionEvent.BUTTON_BACK,
    MotionEvent.BUTTON_FORWARD,
)

/** Where translated input goes; the real one forwards to the native stream. */
interface StreamSink {
    fun controllerArrived(slot: Int, mask: Int, vendorId: Int, productId: Int, buttons: Int, rumble: Boolean)

    fun controller(slot: Int, mask: Int, state: PadState)

    /** Returns false for a key the PC has no match for. */
    fun key(keyCode: Int, deviceId: Int, down: Boolean, modifiers: Int): Boolean

    fun mouseMove(dx: Int, dy: Int)

    fun mouseButton(button: Int, down: Boolean)

    fun scroll(amount: Int)
}

data class PadState(
    val buttons: Int = 0,
    val leftTrigger: Int = 0,
    val rightTrigger: Int = 0,
    val leftX: Int = 0,
    val leftY: Int = 0,
    val rightX: Int = 0,
    val rightY: Int = 0,
    val hatButtons: Int = 0,
) {
    val allButtons get() = buttons or hatButtons
}

/**
 * Turns Android key and motion events into GameStream input. Back on the remote is sent as B
 * when released, so holding it can open the menu instead; Select+Start does the same on a controller.
 * Adding both shoulder buttons leaves the stream, once every button is up so none reaches the next screen.
 */
class StreamInput(
    private val sink: StreamSink,
    private val onMenuHold: (Boolean) -> Unit,
    private val onLeave: () -> Unit,
) {
    private val slots = mutableMapOf<Int, Int>()
    private val pads = Array(MAX_CONTROLLERS) { PadState() }
    private var mask = 0
    private val heldKeys = mutableSetOf<HeldKey>()
    private var backDown = false
    private var leavingSlot: Int? = null
    private var mouseButtons = 0

    var rumble = true

    fun deviceForSlot(slot: Int): Int? = slots.entries.firstOrNull { it.value == slot }?.key

    fun onKey(event: KeyEvent): Boolean {
        val device = event.device
        val down = event.action == KeyEvent.ACTION_DOWN
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return false
        if (event.keyCode == KeyEvent.KEYCODE_HOME) return false
        if (event.repeatsMouseButton()) return true
        if (device != null && device.isGamepad()) {
            GAMEPAD_BUTTONS[event.keyCode]?.let { flag -> return press(device, flag, down) }
            return triggerKey(device, event.keyCode, down)
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return remoteBack(device, event, down)
        if (device != null && device.isFullKeyboard()) {
            return keyboardKey(event, down)
        }
        REMOTE_BUTTONS[event.keyCode]?.let { flag -> return press(device, flag, down) }
        return false
    }

    fun onMotion(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK) && event.action == MotionEvent.ACTION_MOVE) {
            val device = event.device ?: return false
            val slot = slotFor(device) ?: return false
            update(slot) { it.withAxes(event) }
            return true
        }
        return event.isFromMouse() && mouse(event)
    }

    fun releaseAll() {
        leavingSlot = null
        for (slot in pads.indices) if (pads[slot] != PadState()) update(slot) { PadState() }
        mouseButtonsChanged(0)
        releaseKeys { true }
    }

    private fun remoteBack(device: InputDevice?, event: KeyEvent, down: Boolean): Boolean {
        if (down && event.repeatCount == 0) {
            backDown = true
            onMenuHold(true)
        } else if (!down && backDown) {
            backDown = false
            onMenuHold(false)
            if (!event.isCanceled) {
                press(device, B_FLAG, true)
                press(device, B_FLAG, false)
            }
        }
        return true
    }

    private fun keyboardKey(event: KeyEvent, down: Boolean): Boolean {
        if (!sink.key(event.keyCode, event.deviceId, down, modifiers(event))) return false
        val key = HeldKey(event.deviceId, event.keyCode)
        if (down) heldKeys += key else heldKeys -= key
        return true
    }

    private fun releaseKeys(which: (HeldKey) -> Boolean) {
        val released = heldKeys.filter(which)
        heldKeys -= released.toSet()
        released.forEach { sink.key(it.keyCode, it.deviceId, down = false, modifiers = 0) }
    }

    /** Releases a keyboard's keys, and unplugs a controller so it gets its old number back when it returns. */
    fun deviceRemoved(deviceId: Int) {
        releaseKeys { it.deviceId == deviceId }
        val slot = slots.remove(deviceId) ?: return
        mask = mask and (1 shl slot).inv()
        val before = pads[slot]
        pads[slot] = PadState()
        if (leavingSlot == slot) leavingSlot = null
        if (before.holds(MENU_COMBO)) onMenuHold(false)
        sink.controller(slot, mask, PadState())
    }

    /** Tells a new connection which controllers there are and what they hold. */
    fun announceControllers() {
        for ((deviceId, slot) in slots) {
            announce(slot, InputDevice.getDevice(deviceId))
            sink.controller(slot, mask, pads[slot])
        }
    }

    /** Called when the stream stops taking input while Back is held, so the release does not also press B. */
    fun cancelHeldBack() {
        backDown = false
    }

    private fun press(device: InputDevice?, flag: Int, down: Boolean): Boolean {
        val slot = (if (device != null) slotFor(device) else null) ?: firstSlot() ?: return false
        update(slot) { it.copy(buttons = if (down) it.buttons or flag else it.buttons and flag.inv()) }
        return true
    }

    private fun triggerKey(device: InputDevice, keyCode: Int, down: Boolean): Boolean {
        val value = if (down) TRIGGER_MAX else 0
        val slot = slotFor(device) ?: return false
        when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_L2 -> if (!device.hasAxis(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE)) update(slot) { it.copy(leftTrigger = value) }
            KeyEvent.KEYCODE_BUTTON_R2 -> if (!device.hasAxis(MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS)) update(slot) { it.copy(rightTrigger = value) }
            else -> return false
        }
        return true
    }

    private fun update(slot: Int, change: (PadState) -> PadState) {
        val before = pads[slot]
        val after = change(before)
        pads[slot] = after
        val heldMenu = holdsMenu(slot, before)
        if (after.holds(LEAVE_COMBO)) leavingSlot = slot
        val holdsMenu = holdsMenu(slot, after)
        if (heldMenu != holdsMenu) onMenuHold(holdsMenu)
        if (after != before) sink.controller(slot, mask, after)
        if (leavingSlot == slot && after.allButtons == 0) {
            leavingSlot = null
            onLeave()
        }
    }

    private fun holdsMenu(slot: Int, state: PadState) = leavingSlot != slot && state.holds(MENU_COMBO)

    private fun firstSlot(): Int? {
        if (slots.isEmpty()) {
            mask = mask or 1
            announce(0, null)
            slots[REMOTE_DEVICE] = 0
        }
        return slots.values.minOrNull()
    }

    private fun slotFor(device: InputDevice): Int? {
        if (!device.isGamepad()) return firstSlot()
        slots[device.id]?.let { return it }
        slots.remove(REMOTE_DEVICE)?.let { remoteSlot ->
            slots[device.id] = remoteSlot
            announce(remoteSlot, device)
            return remoteSlot
        }
        val free = (0 until MAX_CONTROLLERS).firstOrNull { it !in slots.values } ?: return null
        slots[device.id] = free
        mask = mask or (1 shl free)
        announce(free, device)
        return free
    }

    /** The remote has no controller details to send, so it goes without a [device]. */
    private fun announce(slot: Int, device: InputDevice?) = sink.controllerArrived(
        slot, mask, device?.vendorId ?: 0, device?.productId ?: 0, SUPPORTED_BUTTONS, rumble = device != null && canRumble(device),
    )

    private fun canRumble(device: InputDevice) = rumble && device.vibratorManager.vibratorIds.isNotEmpty()

    private fun mouse(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_HOVER_MOVE -> {
                val dx = event.movement(MotionEvent.AXIS_RELATIVE_X)
                val dy = event.movement(MotionEvent.AXIS_RELATIVE_Y)
                if (dx != 0 || dy != 0) sink.mouseMove(dx, dy)
            }
            MotionEvent.ACTION_SCROLL -> {
                val amount = (event.getAxisValue(MotionEvent.AXIS_VSCROLL) * 120).roundToInt()
                if (amount != 0) sink.scroll(amount)
            }
        }
        mouseButtonsChanged(event.buttonState)
        return true
    }

    private fun mouseButtonsChanged(state: Int) {
        val changed = state xor mouseButtons
        if (changed == 0) return
        mouseButtons = state
        MOUSE_BUTTONS.forEachIndexed { index, button ->
            if (changed and button != 0) sink.mouseButton(index + 1, state and button != 0)
        }
    }

    private data class HeldKey(val deviceId: Int, val keyCode: Int)

    private companion object {
        const val REMOTE_DEVICE = Int.MIN_VALUE
    }
}

private fun PadState.holds(combo: Int) = allButtons and combo == combo

private fun PadState.withAxes(event: MotionEvent): PadState {
    val device = event.device ?: return this
    val rightX = if (device.hasAxis(MotionEvent.AXIS_Z)) MotionEvent.AXIS_Z else MotionEvent.AXIS_RX
    val rightY = if (device.hasAxis(MotionEvent.AXIS_RZ)) MotionEvent.AXIS_RZ else MotionEvent.AXIS_RY
    val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
    val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
    var hat = 0
    if (hatX <= -DPAD_THRESHOLD) hat = hat or LEFT_FLAG
    if (hatX >= DPAD_THRESHOLD) hat = hat or RIGHT_FLAG
    if (hatY <= -DPAD_THRESHOLD) hat = hat or UP_FLAG
    if (hatY >= DPAD_THRESHOLD) hat = hat or DOWN_FLAG
    return copy(
        leftX = stick(event.getAxisValue(MotionEvent.AXIS_X)),
        leftY = -stick(event.getAxisValue(MotionEvent.AXIS_Y)),
        rightX = stick(event.getAxisValue(rightX)),
        rightY = -stick(event.getAxisValue(rightY)),
        leftTrigger = trigger(maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)), leftTrigger, device, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE),
        rightTrigger = trigger(maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS)), rightTrigger, device, MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS),
        hatButtons = hat,
    )
}

/** Adds up every sample in the event, because each one only holds the movement since the sample before it. */
internal fun MotionEvent.movement(axis: Int): Int =
    ((0 until historySize).sumOf { getHistoricalAxisValue(axis, it).toDouble() } + getAxisValue(axis)).roundToInt()

private fun stick(value: Float): Int = if (abs(value) < DEADZONE) 0 else (value.coerceIn(-1f, 1f) * STICK_MAX).roundToInt()

private fun trigger(value: Float, previous: Int, device: InputDevice, vararg axes: Int): Int =
    if (device.hasAxis(*axes)) (value.coerceIn(0f, 1f) * TRIGGER_MAX).roundToInt() else previous

private fun InputDevice.hasAxis(vararg axes: Int): Boolean = axes.any { getMotionRange(it) != null }

private fun InputEvent.isFromMouse() =
    isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE) || isFromSource(InputDevice.SOURCE_MOUSE)

/** Android sends a mouse's side buttons a second time, as keys. */
private fun KeyEvent.repeatsMouseButton() =
    isFromMouse() && (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_FORWARD)

/** Includes a controller's own Back, which is its Select button. */
internal fun KeyEvent.isControllerButton(): Boolean =
    device?.isGamepad() == true && (keyCode in GAMEPAD_BUTTONS || KeyEvent.isGamepadButton(keyCode))

private fun InputDevice.isGamepad(): Boolean =
    supportsSource(InputDevice.SOURCE_GAMEPAD) || supportsSource(InputDevice.SOURCE_JOYSTICK)

private fun InputDevice.isFullKeyboard(): Boolean =
    !isVirtual && keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC && supportsSource(InputDevice.SOURCE_KEYBOARD)

private fun modifiers(event: KeyEvent): Int {
    var flags = 0
    if (event.isShiftPressed) flags = flags or 0x01
    if (event.isCtrlPressed) flags = flags or 0x02
    if (event.isAltPressed) flags = flags or 0x04
    if (event.isMetaPressed) flags = flags or 0x08
    return flags
}
