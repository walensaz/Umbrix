package umbrix.ui.screen

/**
 * Press-and-release state machine for IntelliJ-style Double-Shift detection.
 *
 * Prevents false positives when holding `Shift` to type capital letters:
 * - OS key-repeat `KeyDown(Shift)` events while Shift is already held are ignored.
 * - Any non-Shift key pressed during either Shift press cancels the sequence immediately.
 * - Holding Shift longer than [maxTapHoldMs] disqualifies that press from counting as a tap.
 * - Triggers only on the clean `KeyUp` of two consecutive short Shift taps within [maxDoubleTapGapMs].
 */
class DoubleShiftDetector(
    private val maxTapHoldMs: Long = 250L,
    private val maxDoubleTapGapMs: Long = 350L
) {
    private sealed interface State {
        data object Idle : State
        data class FirstHeld(val downTimeMs: Long) : State
        data class FirstTapDone(val upTimeMs: Long) : State
        data class SecondHeld(val downTimeMs: Long) : State
    }

    private var state: State = State.Idle

    fun reset() {
        state = State.Idle
    }

    /**
     * Processes a single keyboard event and returns `true` if a clean Double-Shift tap completed.
     */
    fun onKeyEvent(
        isShiftKey: Boolean,
        isKeyDown: Boolean,
        isKeyUp: Boolean,
        hasOtherModifiers: Boolean,
        nowMs: Long
    ): Boolean {
        if (hasOtherModifiers) {
            state = State.Idle
            return false
        }

        if (!isShiftKey) {
            if (isKeyDown) {
                state = State.Idle
            }
            return false
        }

        if (isKeyDown) {
            when (val current = state) {
                is State.Idle -> {
                    state = State.FirstHeld(nowMs)
                }
                is State.FirstHeld -> {
                    // Ignore OS key-repeat KeyDown while Shift is still held
                }
                is State.FirstTapDone -> {
                    val gapMs = nowMs - current.upTimeMs
                    state = if (gapMs in 0..maxDoubleTapGapMs) {
                        State.SecondHeld(nowMs)
                    } else {
                        State.FirstHeld(nowMs)
                    }
                }
                is State.SecondHeld -> {
                    // Ignore OS key-repeat KeyDown while Shift is still held
                }
            }
            return false
        }

        if (isKeyUp) {
            return when (val current = state) {
                is State.FirstHeld -> {
                    val holdMs = nowMs - current.downTimeMs
                    state = if (holdMs in 0..maxTapHoldMs) {
                        State.FirstTapDone(nowMs)
                    } else {
                        State.Idle
                    }
                    false
                }
                is State.SecondHeld -> {
                    val holdMs = nowMs - current.downTimeMs
                    state = State.Idle
                    holdMs in 0..maxTapHoldMs
                }
                is State.Idle, is State.FirstTapDone -> {
                    state = State.Idle
                    false
                }
            }
        }

        return false
    }
}
