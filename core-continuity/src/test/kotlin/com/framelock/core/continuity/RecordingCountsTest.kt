package com.framelock.core.continuity

import com.framelock.core.continuity.ContinuityCoordinator.SampleCounts
import com.framelock.core.model.*
import org.junit.Assert.*
import org.junit.Test

class RecordingCountsTest {
    @Test fun fiveSecondTakePreservesBothStreamsThroughLiveBufferResetAndStop() {
        val c = ContinuityCoordinator(ScriptParser())
        c.setSceneSetup(SceneSetup(listOf(Subject("a", "A", Vec2(0.0, 0.0))), listOf(NoAxis)))
        val pose = CameraPose(0, 0.0, 1.5, 0.0)
        c.onCameraPose(pose)
        c.lockShot(0)
        c.onMotionSample(MotionSample(0, 0.1))
        assertTrue(c.startTakeRecording())
        assertEquals(SampleCounts(0, 0, 0), c.recordingCounts())
        repeat(250) { i ->
            val ms = 20L * (i + 1)
            c.onMotionSample(MotionSample(ms, 0.1))
            if (i % 2 == 1) c.onCameraPose(pose.copy(timestampMs = ms,
                trackingState = if (i == 99) TrackingState.PAUSED else TrackingState.TRACKING), null)
            if (i == 99) {
                c.clearLiveMotion()
                assertFalse(c.startTakeRecording())
                assertEquals(SampleCounts(50, 49, 100), c.recordingCounts())
            }
        }
        val expected = SampleCounts(125, 124, 250)
        assertEquals(expected, c.recordingCounts())
        val review = c.stopTakeAndAnalyze(emptyList())!!
        assertNull(c.recordingCounts())
        assertNull(c.stopTakeAndAnalyze(emptyList()))
        assertEquals(expected, c.snapshotCounts(review.shotNumber))
        assertTrue(review.extraChecks.single { it.checkName == "shake" }.passed)
        assertTrue(c.startTakeRecording())
        assertEquals(SampleCounts(0, 0, 0), c.recordingCounts())
    }
}
