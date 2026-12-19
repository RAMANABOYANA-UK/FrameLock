package com.framelock.app

import com.framelock.core.model.TrackingState
import org.junit.Assert.*
import org.junit.Test

class TakeSourceTest {
    @Test fun stagedPoseIsNotALiveFeedEvenWithCameraPreview() {
        assertEquals(TakeSource.STAGED, takeSource(live = false, replay = false, testActors = true))
        assertEquals(TakeSource.REPLAY, takeSource(live = false, replay = true, testActors = true))
        assertEquals(TakeSource.NONE, takeSource(live = false, replay = false, testActors = false))
    }

    @Test fun recordingNeedsGyroEvenWithLivePanelClosed() {
        val live = takeSource(live = true, replay = false, testActors = false)
        assertTrue(needsGyro(live, recording = true, liveShot = false))
        assertFalse(needsGyro(live, recording = false, liveShot = false))
        assertFalse(needsGyro(TakeSource.REPLAY, recording = true, liveShot = true))
    }

    @Test fun onlyOneTakeActionIsEnabledAtATime() {
        for (recording in listOf(false, true)) {
            val buttons = takeButtons(0, 1, true, TrackingState.TRACKING, recording)
            assertEquals(!recording, buttons.start)
            assertEquals(recording, buttons.stop)
        }
    }
}
