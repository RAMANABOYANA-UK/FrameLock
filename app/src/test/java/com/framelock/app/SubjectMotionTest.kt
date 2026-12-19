package com.framelock.app

import com.framelock.app.ar.ActorPlacement
import com.framelock.app.ar.ActorPositions
import com.framelock.app.ar.MotionClock
import com.framelock.core.continuity.ContinuityCoordinator
import com.framelock.core.continuity.LockResult
import com.framelock.core.continuity.ScriptParser
import com.framelock.core.model.*
import org.junit.Assert.*
import org.junit.Test

class SubjectMotionTest {
    private val setup = SceneSetup(listOf(Subject("A", "Subject", Vec2(0.0, 0.0))), listOf(NoAxis))
    private val plan = singlePlan(ShotLibrary.load().associateBy { it.id })
    private val pose = CameraPose(2000, 0.0, 1.5, 0.0)

    @Test fun sensorMagnitudeAndMonotonicClockOffset() {
        val clock = MotionClock()
        assertNull(clock.sample(0, 1f, 0f, 0f))
        clock.align(5000L, 10_000_000_000L)
        assertEquals(MotionSample(5020, 5.0), clock.sample(10_020_999_999, -3f, 4f, 0f))
        clock.align(5200, 10_500_000_000L)
        assertEquals(MotionSample(5040, 13.0), clock.sample(10_040_000_000, 3f, -4f, 12f))
        assertNull(clock.sample(10_060_000_000, Float.NaN, 0f, 0f))
        clock.reset()
        assertNull(clock.sample(10_080_000_000, 0f, 0f, 0f))
    }

    @Test fun oneSubjectNeedsOneMarkAndNoFakeActor() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        coordinator.loadScene(plan)
        val placement = ActorPlacement(coordinator::setActorSetup)
        placement.configureSingleSubject(coordinator::setSceneSetup)
        assertFalse(SubjectMode.SINGLE.ready(coordinator.sceneSetup.value))
        assertTrue(SubjectMode.SINGLE.placement(ActorPositions()).contains("once"))
        placement.placeTestActors()
        assertNull(placement.positions.b)
        assertNull(coordinator.actorSetup.value)
        assertTrue(SubjectMode.SINGLE.ready(coordinator.sceneSetup.value))
        assertFalse(SubjectMode.DIALOGUE.ready(coordinator.sceneSetup.value))
        assertFalse(SubjectMode.SINGLE.placement(placement.positions).contains("Actor B"))
        coordinator.onCameraPose(pose)
        assertTrue(coordinator.lockAllFromMaster() is LockResult.LockedWithoutAxis)
        assertTrue(coordinator.startTakeRecording())
        coordinator.onCameraPose(pose)
        val rows = reviewRows(coordinator.stopTakeAndAnalyze(emptyList())!!)
        assertEquals("Not applicable", rows.scored.first().label)
        assertTrue(rows.scored.first().points.isEmpty())
        assertEquals("Not verified", rows.advisory.single { it.title == "Shake" }.label)
        assertFalse(rows.canKeep)
        placement.configureSingleSubject(null)
        placement.placeTestActors()
        assertTrue(SubjectMode.DIALOGUE.ready(coordinator.sceneSetup.value))
    }

    @Test fun liveShakeIsGreyWithoutGyroOrTracking() {
        val panel = LiveShotPanel()
        val shot = plan.shots.first()
        val rows = panel.evaluateScene(shot, setup, pose.position, pose, emptyList())
        assertFalse(rows.any { it.ruleId == "line" })
        assertEquals(RuleVerdict.PASS, rows.single { it.ruleId == "distance" }.verdict)
        val unavailable = rows.single { it.ruleId == "shake" }
        assertEquals(RuleVerdict.UNVERIFIED, unavailable.verdict)
        assertTrue(unavailable.reason.contains("Not verified"))
        assertEquals(LineWarning.GREY.color, verdictColor(unavailable.verdict))
        val samples = List(51) { MotionSample(1000L + 20L * it, 0.1) }
        val measured = panel.evaluateScene(shot, setup, pose.position, pose, samples).single { it.ruleId == "shake" }
        assertEquals(RuleVerdict.PASS, measured.verdict)
        assertTrue(measured.reason.contains("0.10 rad/s"))
        val lost = pose.copy(trackingState = TrackingState.PAUSED)
        assertTrue(panel.evaluateScene(shot, setup, pose.position, lost, samples).all { it.verdict == RuleVerdict.UNVERIFIED })
    }
}
