package umbrix.ui.screen

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DoubleShiftDetectorTest {

    @Test
    fun holdingShiftWithOsAutoRepeatNeverTriggers() {
        val detector = DoubleShiftDetector(maxTapHoldMs = 250L, maxDoubleTapGapMs = 350L)

        // Initial Shift press
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1000L))
        // Repeated OS KeyDown events while user holds Shift to type a capital letter
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1250L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1300L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1350L))
        // Release after holding
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1500L))
    }

    @Test
    fun holdingShiftTooLongThenTappingDoesNotTrigger() {
        val detector = DoubleShiftDetector(maxTapHoldMs = 250L, maxDoubleTapGapMs = 350L)

        // Long hold (400ms > 250ms)
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1000L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1400L))

        // Quick tap right after
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1480L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1550L))
    }

    @Test
    fun typingCapitalLetterCancelsSequence() {
        val detector = DoubleShiftDetector(maxTapHoldMs = 250L, maxDoubleTapGapMs = 350L)

        // First Shift tap
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1000L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1080L))

        // Second Shift press, followed by typing 'A'
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1150L))
        assertFalse(detector.onKeyEvent(isShiftKey = false, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1200L))
        assertFalse(detector.onKeyEvent(isShiftKey = false, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1230L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1260L))
    }

    @Test
    fun twoCleanShortShiftTapsTriggersOnceAndResets() {
        val detector = DoubleShiftDetector(maxTapHoldMs = 250L, maxDoubleTapGapMs = 350L)

        // Tap 1: Down -> Up (80ms hold)
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1000L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1080L))

        // Tap 2: Down -> Up (100ms gap, 90ms hold)
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1180L))
        assertTrue(detector.onKeyEvent(isShiftKey = true, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1270L))

        // Third tap immediately after should NOT trigger (must require a fresh pair)
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1350L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1420L))
    }

    @Test
    fun gapExceedingDoubleTapWindowDoesNotTrigger() {
        val detector = DoubleShiftDetector(maxTapHoldMs = 250L, maxDoubleTapGapMs = 350L)

        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1000L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1080L))

        // 500ms gap > 350ms
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1580L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1650L))
    }

    @Test
    fun ctrlOrAltModifierCancelsSequence() {
        val detector = DoubleShiftDetector(maxTapHoldMs = 250L, maxDoubleTapGapMs = 350L)

        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = false, nowMs = 1000L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1080L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = true, isKeyUp = false, hasOtherModifiers = true, nowMs = 1150L))
        assertFalse(detector.onKeyEvent(isShiftKey = true, isKeyDown = false, isKeyUp = true, hasOtherModifiers = false, nowMs = 1220L))
    }
}
