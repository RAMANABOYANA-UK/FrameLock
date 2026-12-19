package com.framelock.core.continuity

import com.framelock.core.model.*
import com.framelock.core.model.RuleVerdict.*
import org.junit.Assert.*
import org.junit.Test

class ShakeRuleTest {
    private val actors = ActorSetup(actorA = Vec2(-1.0, 0.0), actorB = Vec2(1.0, 0.0))
    private val shot = DemoSceneProvider.cafeScene().shots.first()
    private fun samples(value: Double) = List(51) { MotionSample(it * 20L, value) }
    private fun evaluate(data: List<MotionSample>, movement: Movement = Movement.STATIC) =
        ShakeRule.evaluate(RuleContext(actors.toSceneSetup(), shot.copy(movement = movement),
            PoseGenerator.hold(), motionSamples = data))

    @Test fun steadyNoisyAndHandheldLimits() {
        assertEquals(PASS, evaluate(samples(0.35)).verdict)
        assertEquals("Shake was 0.10 rad/s. Keep shake at or below 0.35 rad/s.", evaluate(samples(0.1)).reason)
        val noisy = evaluate(List(51) { MotionSample(it * 20L, if (it % 2 == 0) 0.0 else 0.70) })
        assertEquals(FAIL, noisy.verdict)
        assertEquals("Shake was 0.49 rad/s. Keep shake at or below 0.35 rad/s.", noisy.reason)
        assertEquals(PASS, evaluate(samples(0.8), Movement.HANDHELD).verdict)
        assertEquals(FAIL, evaluate(samples(0.81), Movement.HANDHELD).verdict)
        assertEquals(GuidanceLevel.LIVE, ShotLibrary["handheld"]!!.guidanceLevel)
    }

    @Test fun smoothTurnsAreRemovedButRapidChangesRemain() {
        val jitter = List(101) { MotionSample(it * 20L, if (it % 2 == 0) 0.0 else 1.6) }
        for (move in listOf(Movement.PAN, Movement.DOLLY_IN, Movement.DOLLY_OUT, Movement.ARC)) {
            val smooth = evaluate(samples(1.2), move)
            assertEquals(PASS, smooth.verdict)
            assertEquals("Shake was 0.00 rad/s. Keep shake at or below 0.50 rad/s.", smooth.reason)
            assertEquals(FAIL, evaluate(jitter, move).verdict)
        }
    }

    @Test fun countDurationAndInvalidSamples() {
        val sparse = evaluate(List(14) { MotionSample(it * 100L, 0.2) })
        assertEquals(UNVERIFIED, sparse.verdict)
        assertEquals("Not verified. Got 14 gyro samples over 1300 ms. Need at least 15 samples over 1000 ms.", sparse.reason)
        assertEquals(UNVERIFIED, evaluate(emptyList()).verdict)
        assertEquals(UNVERIFIED, evaluate(samples(0.0).dropLast(1)).verdict)
        assertEquals(UNVERIFIED, evaluate(samples(Double.NaN)).verdict)
        assertEquals(PASS, evaluate(List(15) { MotionSample(it * 100L, 0.1) }).verdict)
    }

    @Test fun liveUsesOnlyLastTwoSeconds() {
        val data = List(201) { MotionSample(it * 20L, if (it < 100) 2.0 else 0.1) }
        val ctx = RuleContext(actors.toSceneSetup(), shot, listOf(CameraPose(4000, 0.0, 1.0, 0.0)), motionSamples = data)
        assertEquals(FAIL, ShakeRule.evaluate(ctx).verdict)
        assertEquals(PASS, RuleRegistry.evaluateLive(ctx).single { it.ruleId == "shake" }.verdict)
        assertEquals(UNVERIFIED, RuleRegistry.evaluateLive(ctx.copy(motionSamples = data.take(50))).single { it.ruleId == "shake" }.verdict)
    }

    @Test fun coordinatorKeepsMotionInSnapshotButNeverChangesPublishedDialogueScore() {
        val c = ContinuityCoordinator(ScriptParser())
        c.setActorSetup(actors)
        val poses = PoseGenerator.hold()
        c.lockAllFromMaster(poses.first().position)
        assertTrue(c.startTakeRecording())
        poses.forEach(c::onCameraPose)
        samples(1.0).forEach(c::onMotionSample)
        val review = c.stopTakeAndAnalyze(emptyList())!!
        val baseline = TakeAnalyzer().analyzeTake(actors, shot, poses, emptyList())
        assertEquals(baseline.copy(extraChecks = emptyList()), review.copy(extraChecks = emptyList()))
        val shake = review.extraChecks.single { it.checkName == "shake" }
        assertFalse(shake.passed || shake.inconclusive)
        assertEquals(0, shake.weight)
        assertEquals(shake, c.keepLatestTakeAsIntentional(1)!!.extraChecks.single { it.checkName == "shake" })
        assertTrue(c.startTakeRecording())
        assertTrue(c.stopTakeAndAnalyze(emptyList())!!.extraChecks.single { it.checkName == "shake" }.inconclusive)
    }
}
