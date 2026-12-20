package com.framelock.app.capture

import org.junit.Assert.*
import org.junit.Test

class CapturePolicyTest {
    @Test fun stillQualityModesAreSelectedOnlyWhenAdvertised() {
        assertEquals(2,stillProcessingMode(intArrayOf(0,1,2),2))
        assertNull(stillProcessingMode(intArrayOf(0,1),2))
        assertNull(stillProcessingMode(null,2))
    }
    @Test fun videoStartAndStopOccurOnceAndOnlyAfterPreview() {
        val s = CaptureState()
        assertFalse(s.transition(Stage.STARTING))
        assertTrue(s.transition(Stage.READY))
        assertTrue(s.transition(Stage.STARTING))
        assertFalse(s.transition(Stage.STARTING))
        assertTrue(s.transition(Stage.RECORDING))
        assertTrue(s.transition(Stage.SAVING))
        assertFalse(s.transition(Stage.SAVING))
        assertTrue(s.transition(Stage.CLOSED))
        assertFalse(s.transition(Stage.RECORDING))
    }

    @Test fun interruptionInvalidatesLateCallbacksInEveryState() {
        val path = listOf(Stage.READY, Stage.STARTING, Stage.RECORDING, Stage.SAVING)
        for (n in 0..path.size) {
            val s = CaptureState()
            path.take(n).forEach { assertTrue(s.transition(it)) }
            assertTrue(s.transition(Stage.CLOSED))
            Stage.entries.forEach { assertFalse(s.transition(it)) }
        }
    }

    @Test fun photoCannotBecomeVideoDuringSave() {
        val s = CaptureState()
        assertTrue(s.transition(Stage.READY))
        assertTrue(s.transition(Stage.SAVING))
        assertFalse(s.transition(Stage.STARTING))
        assertTrue(s.transition(Stage.CLOSED))
    }

    @Test fun cameraAndEncoderMustAgreeBeforeOffering1080p() {
        val hd = Format(1280, 720, 30, 5_000_000)
        val full = Format(1920, 1080, 30, 10_000_000)
        val profiles = listOf(hd, full, full, full.copy(width = 3840), hd.copy(fps = 60))
        val outputs = setOf(1280 to 720, 1920 to 1080, 3840 to 1080)
        assertEquals(listOf(full, hd), videoOptions(profiles, outputs))
        assertEquals(listOf(hd), videoOptions(profiles, setOf(1280 to 720)))
        assertTrue(videoOptions(profiles, emptySet()).isEmpty())
    }

    @Test fun recordingReservesStorageAndRejectsTinyBudgets() {
        assertEquals(0L, recordingBudget(RESERVE_BYTES + 10, 10_000_000))
        assertEquals(20_000_000L, recordingBudget(RESERVE_BYTES + 20_000_000, 10_000_000))
    }

    @Test fun emptyProfilesCanStillUseVerifiedAvcOutputs() {
        val outputs = setOf(1920 to 1080, 1280 to 720, 640 to 480)
        val options = adaptiveVideoOptions(emptyList(), outputs, listOf(30, 24)) {
            it.width <= 1280 && it.fps == 24
        }
        assertEquals(listOf(1280, 640), options.map { it.width })
        assertTrue(adaptiveVideoOptions(emptyList(), outputs, listOf(30)) { false }.isEmpty())
    }

    @Test fun failedRecordingCanRestorePreview() {
        val state = CaptureState()
        assertTrue(state.transition(Stage.READY))
        assertTrue(state.transition(Stage.STARTING))
        assertTrue(state.transition(Stage.READY))
        assertTrue(state.transition(Stage.STARTING))
    }

    @Test fun rearSensorRotationWraps() {
        assertEquals(90, outputRotation(90, 0))
        assertEquals(270, outputRotation(90, 180))
        assertEquals(0, outputRotation(270, 270))
    }
}
