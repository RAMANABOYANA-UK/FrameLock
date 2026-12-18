package com.framelock.app

import com.framelock.core.continuity.DemoSceneProvider
import com.framelock.core.continuity.MeasuredDistance
import com.framelock.core.model.*
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveDepthTest {
    @Test fun liveDistanceUsesOnlyThisFramesDepthAndRequiresTracking() {
        val panel = LiveShotPanel()
        val shot = DemoSceneProvider.cafeScene().shots.first().copy(targetDistanceM = 2.0)
        val scene = SceneSetup(listOf(Subject("a", "Riya", Vec2(0.0, 0.0))), listOf(NoAxis))
        fun verdict(ms: Long, depth: MeasuredDistance?, state: TrackingState = TrackingState.TRACKING): RuleVerdict {
            val pose = CameraPose(ms, 0.0, 2.0, 0.0, state)
            return panel.evaluateScene(shot, scene, pose.position, pose, emptyList(), depth)
                .single { it.ruleId == "distance" }.verdict
        }
        val far = MeasuredDistance(4.0, 128 / 255.0)
        assertEquals(RuleVerdict.FAIL, verdict(0, far))
        assertEquals(RuleVerdict.UNVERIFIED, verdict(100, far.copy(confidence = 127 / 255.0)))
        assertEquals(RuleVerdict.PASS, verdict(200, null))
        assertEquals(RuleVerdict.UNVERIFIED, verdict(300, far, TrackingState.PAUSED))
    }
}
