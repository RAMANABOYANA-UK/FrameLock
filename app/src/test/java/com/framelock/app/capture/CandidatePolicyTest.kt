package com.framelock.app.capture

import org.junit.Assert.*
import org.junit.Test

class CandidatePolicyTest {
    @Test fun rateNeedsAContainingRangeAndPrefersFixed() {
        val ranges = listOf(15..30, 24..24, 12..24, 30..30)
        assertEquals(24..24, selectAeRange(24, ranges))
        assertEquals(15..30, selectAeRange(25, ranges))
        assertNull(selectAeRange(60, ranges))
        assertNull(selectAeRange(30, emptyList()))
    }
    @Test fun unavailableVideoNeverStartsCaptureOrTimeout() {
        val state = CaptureState()
        assertFalse(state.canCapture(Mode.VIDEO, 30))
        state.transition(Stage.READY)
        repeat(3) { assertFalse(state.canCapture(Mode.VIDEO, 0)) }
        assertTrue(state.canCapture(Mode.PHOTO, 0))
        assertTrue(state.canCapture(Mode.VIDEO, 30))
        state.transition(Stage.CLOSED)
        assertFalse(state.canCapture(Mode.PHOTO, 0))
    }
}
