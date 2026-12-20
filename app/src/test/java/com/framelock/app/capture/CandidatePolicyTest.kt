package com.framelock.app.capture

import org.junit.Assert.*
import org.junit.Test

class CandidatePolicyTest {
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
