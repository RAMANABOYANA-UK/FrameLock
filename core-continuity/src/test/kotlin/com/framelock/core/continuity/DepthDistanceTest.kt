package com.framelock.core.continuity

import com.framelock.core.model.*
import com.framelock.core.model.RuleVerdict.*
import org.junit.Assert.*
import org.junit.Test

class DepthDistanceTest {
    private val scene = SceneSetup(listOf(Subject("a", "Riya", Vec2(0.0, 0.0))), listOf(NoAxis))
    private val shot = DemoSceneProvider.cafeScene().shots[1].copy(targetDistanceM = 2.0)
    private val ctx = RuleContext(scene, shot, PoseGenerator.hold(z = 2.0))

    @Test fun missingDepthFallsBackToPoseAndRequiresEvidence() {
        assertEquals(PASS, DistanceRule.evaluate(ctx).verdict)
        assertEquals(FAIL, DistanceRule.evaluate(ctx.copy(poses = PoseGenerator.hold(z = 4.0))).verdict)
        assertEquals(UNVERIFIED, DistanceRule.evaluate(ctx.copy(poses = emptyList())).verdict)
    }

    @Test fun depthOverridesConflictingPosesAtConfidenceBoundary() {
        val live = RuleRegistry.evaluateLive(ctx.copy(measuredDistance = MeasuredDistance(4.0, 0.5)))
            .single { it.ruleId == "distance" }
        assertEquals(FAIL, live.verdict)
        assertTrue(live.reason.contains("4.00 m from the surface at screen centre"))
        val far = ctx.copy(poses = PoseGenerator.hold(z = 4.0), measuredDistance = MeasuredDistance(2.0, 1.0))
        assertEquals(PASS, DistanceRule.evaluate(far).verdict)
    }

    @Test fun weakOrInvalidDepthNeverPassesOnPoseFallback() {
        for (confidence in listOf(null, 0.0, 127 / 255.0, Double.NaN, 1.1)) {
            val weak = ctx.copy(measuredDistance = MeasuredDistance(2.0, confidence))
            assertEquals(UNVERIFIED, DistanceRule.evaluate(weak).verdict)
        }
        assertEquals(UNVERIFIED, DistanceRule.evaluate(ctx.copy(measuredDistance = MeasuredDistance(-1.0, 1.0))).verdict)
    }

    @Test fun takeUsesReliableMedianAndClearsDepthBetweenTakes() {
        val c = ContinuityCoordinator(ScriptParser())
        c.loadScene(c.scenePlan.value.copy(shots = listOf(shot)))
        c.setSceneSetup(scene)
        c.onCameraPose(ctx.poses.first())
        c.lockShot(0)
        fun take(vararg samples: MeasuredDistance?): CheckOutcome {
            assertTrue(c.startTakeRecording())
            samples.forEachIndexed { i, sample -> c.onCameraPose(ctx.poses[i], sample) }
            return c.stopTakeAndAnalyze(emptyList())!!.extraChecks.single { it.checkName == "distance" }
        }
        val weak = MeasuredDistance(2.0, 0.1)
        val far = take(weak, MeasuredDistance(3.0, 0.9), MeasuredDistance(5.0, 0.6))
        assertFalse(far.passed)
        assertTrue(far.reason.contains("4.00 m"))
        assertTrue(take(weak).inconclusive)
        assertTrue(take(null).passed)
    }
}
