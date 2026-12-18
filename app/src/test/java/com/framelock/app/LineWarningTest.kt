package com.framelock.app

import com.framelock.app.ar.ActorPlacement
import com.framelock.app.ar.parsePoseCsv
import com.framelock.core.continuity.ContinuityCoordinator
import com.framelock.core.continuity.LockResult
import com.framelock.core.continuity.ScriptParser
import com.framelock.core.model.LineState
import com.framelock.core.model.TrackingState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineWarningTest {
    @Test fun mapsStatesAndRequiresGoodTracking() {
        val good = TrackingState.TRACKING
        assertEquals(LineWarning.GREEN, lineWarning(LineState.SAFE, good))
        assertEquals(LineWarning.AMBER, lineWarning(LineState.APPROACHING_LINE, good))
        assertEquals(LineWarning.RED, lineWarning(LineState.CROSSED_LINE, good))
        assertEquals(LineWarning.PLANNED, lineWarning(LineState.INTENTIONAL_CROSS, good))
        for (state in listOf(null, LineState.TRACKING_LOST, LineState.AXIS_TOO_SHORT)) {
            assertEquals(LineWarning.GREY, lineWarning(state, good))
        }
        for (tracking in listOf(null, TrackingState.PAUSED, TrackingState.LOST)) {
            assertEquals(LineWarning.GREY, lineWarning(LineState.SAFE, tracking))
            assertEquals(LineWarning.GREY, lineWarning(LineState.CROSSED_LINE, tracking))
        }
    }

    @Test fun replayFromMasterEntersRedOnce() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        ActorPlacement(coordinator::setActorSetup).placeTestActors()
        val poses = File("src/main/assets/table_walk.csv").bufferedReader().use(::parsePoseCsv)
        coordinator.onCameraPose(poses.first())
        assertTrue(coordinator.lockAllFromMaster() is LockResult.Locked)
        val transitions = mutableListOf<Pair<Long, LineWarning>>()
        for (pose in poses) {
            coordinator.onCameraPose(pose)
            val warning = lineWarning(coordinator.liveEvaluation.value?.state, pose.trackingState)
            if (transitions.lastOrNull()?.second != warning) transitions.add(pose.timestampMs to warning)
        }
        assertEquals(
            listOf(0L to LineWarning.GREEN, 4200L to LineWarning.AMBER, 4800L to LineWarning.RED),
            transitions
        )
    }
}
