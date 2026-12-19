package com.framelock.core.continuity

import com.framelock.core.model.*
import org.junit.Assert.*
import org.junit.Test

class SingleSubjectTest {
    private val center = Vec2(2.0, 3.0)
    private val setup = SceneSetup(listOf(Subject("one", "Maya", center)), listOf(NoAxis))
    private val shot = DemoSceneProvider.cafeScene().shots[2].copy(targetDistanceM = 1.0, movement = Movement.ARC)
    private val poses = PoseGenerator.circle(center, 1.0).map { it.copy(pitchRad = 0.04) }

    @Test fun lockAndTakeNeedNoSecondActorOrSide() {
        val c = ContinuityCoordinator(ScriptParser())
        c.loadScene(c.scenePlan.value.copy(shots = listOf(shot)))
        c.setSceneSetup(setup)
        assertEquals(LockResult.NoTracking, c.lockShot(0))
        c.onCameraPose(poses.first())
        assertEquals(LockResult.LockedWithoutAxis(shot.shotNumber), c.lockShot(0))
        assertEquals(poses.first().position, c.lockedSpotForShot(shot.shotNumber))
        assertTrue(c.startTakeRecording())
        poses.forEach(c::onCameraPose)
        assertNull(c.liveEvaluation.value)
        val vision = List(4) { FrameVisionObservation(it * 100L, true, -14.0, 0.28, 0.5, 0.4) }
        val review = c.stopTakeAndAnalyze(vision)!!
        assertTrue(review.lineCheck.inconclusive)
        assertTrue(review.lineCheck.reason.contains("Not applicable"))
        assertEquals(0, review.lineCheck.weight)
        assertTrue(review.crossingEvents.isEmpty())
        assertEquals(100, review.totalScore)
        assertFalse(review.recommendRetake)
        for (id in listOf("pitch", "distance", "path")) assertTrue(review.extraChecks.single { it.checkName == id }.passed)
    }

    @Test fun noLineOrCutEvenWhenPreviousShotMatches() {
        val ctx = RuleContext(setup, shot, poses, shot, center)
        val all = RuleRegistry.evaluateAll(ctx)
        assertTrue(all.none { it.ruleId in listOf("line", "thirty_degree") })
        assertTrue(all.single { it.ruleId == "distance" }.reason.contains("Maya"))
        val live = RuleRegistry.evaluateLive(ctx)
        assertFalse(live.any { it.ruleId == "line" })
        for (id in listOf("pitch", "distance")) assertEquals(RuleVerdict.PASS, live.single { it.ruleId == id }.verdict)
    }

    @Test fun switchingBackToDialogueRequiresNewLocks() {
        val c = ContinuityCoordinator(ScriptParser())
        c.setSceneSetup(setup)
        assertTrue(c.lockAllFromMaster(center) is LockResult.LockedWithoutAxis)
        c.setActorSetup(ActorSetup(actorA = Vec2(-1.0, 0.0), actorB = Vec2(1.0, 0.0)))
        assertTrue(c.lockedSpots.value.isEmpty())
        assertEquals(LockResult.TooCloseToLine, c.lockShot(0, Vec2(0.0, 0.0)))
        assertEquals(LockResult.Locked(1, LegalSide.RIGHT), c.lockShot(0, center))
    }
}
