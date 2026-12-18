package com.framelock.core.continuity

import com.framelock.core.model.*
import com.framelock.core.model.RuleVerdict.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class CoreRulesTest {
    private val g = PoseGenerator
    private val origin = Vec2(0.0, 0.0)
    private val actors = ActorSetup("Riya", origin, "Kabir", Vec2(2.0, 0.0))
    private val shot = DemoSceneProvider.cafeScene().shots[1]
    private val ctx = RuleContext(actors.toSceneSetup(), shot, g.hold())
    private val lost = g.hold().map { it.copy(trackingState = TrackingState.PAUSED) }

    @Test fun lineUsesOriginalCrossingDurationAndTolerance() {
        fun line(z: Double) = LineRule.evaluate(ctx.copy(poses = g.hold(z = z)))
        assertEquals(PASS, line(1.0).verdict)
        assertEquals(PASS, line(-0.02).verdict)
        val bad = line(-0.5)
        assertEquals(FAIL, bad.verdict)
        assertEquals("Crossed the 180° line at 0.0s (2.0s across, max 0.50m onto illegal side).", bad.reason)
        assertEquals(UNVERIFIED, LineRule.evaluate(ctx.copy(poses = lost)).verdict)
        val short = actors.copy(actorB = Vec2(0.01, 0.0))
        assertEquals(UNVERIFIED, LineRule.evaluate(ctx.copy(setup = short.toSceneSetup())).verdict)
    }

    @Test fun rotatedAndMirroredAxesPreserveLegalSide() {
        val rotated = actors.copy(actorB = Vec2(0.0, 2.0)).toSceneSetup()
        assertEquals(PASS, LineRule.evaluate(ctx.copy(setup = rotated, poses = g.hold(-1.0, 0.0))).verdict)
        val mirrored = actors.copy(actorB = Vec2(-2.0, 0.0)).toSceneSetup()
        assertEquals(PASS, LineRule.evaluate(ctx.copy(setup = mirrored, shot = shot.copy(legalSide = LegalSide.LEFT))).verdict)
    }

    @Test fun medianPitchAndFallbackAngles() {
        fun angle(pitch: Double, angle: ShotAngle = ShotAngle.EYE_LEVEL, target: Double? = null) =
            AngleRule.evaluate(RuleContext(ctx.setup, shot.copy(angle = angle, targetPitchRad = target), g.hold(pitch = pitch)))
        assertEquals(PASS, angle(0.14).verdict)
        assertEquals(PASS, angle(-0.17, ShotAngle.HIGH_ANGLE).verdict)
        assertEquals(PASS, angle(0.17, ShotAngle.LOW_ANGLE).verdict)
        assertEquals(PASS, angle(0.47, target = 0.3).verdict)
        assertEquals(UNVERIFIED, angle(0.0).verdict)
        assertFalse(AngleRule.applies(shot.copy(angle = ShotAngle.DUTCH)))
        val bad = angle(0.4, target = 0.1)
        assertEquals(FAIL, bad.verdict)
        assertEquals("Median pitch was 0.40 rad. The plan asks you to stay within 0.17 rad of 0.10 rad.", bad.reason)
        val spikes = g.hold(pitch = 0.1) + g.hold(pitch = 1.4).take(5)
        assertEquals(PASS, AngleRule.evaluate(ctx.copy(poses = spikes, hasPitch = true)).verdict)
    }

    @Test fun medianDistanceResolvesBothSubjectsAndMidpoint() {
        fun check(poses: List<CameraPose>, target: Double, focus: SubjectFocus = SubjectFocus.ACTOR_A) =
            DistanceRule.evaluate(ctx.copy(poses = poses, shot = shot.copy(targetDistanceM = target, subject = focus)))
        assertEquals(PASS, check(g.hold(z = 2.4), 2.0).verdict)
        assertEquals(PASS, check(g.hold(2.0, 1.3), 1.0, SubjectFocus.ACTOR_B).verdict)
        assertEquals(PASS, check(g.hold(1.0, 1.0, noise = 0.03), 1.0, SubjectFocus.BOTH).verdict)
        assertEquals(UNVERIFIED, check(lost, 1.0).verdict)
        val bad = check(g.hold(z = 3.4), 2.0)
        assertEquals(FAIL, bad.verdict)
        assertEquals("Camera was 3.40 m from Riya. The plan asks for 2.00 m within 0.40 m.", bad.reason)
    }

    @Test fun distanceUsesVerticalFieldOfView() {
        assertEquals(1.8, distanceForShotSize(1.8, 0.5, PI / 2), 1e-9)
        assertEquals(sqrt(3.0), distanceForShotSize(2.0, 1.0, PI / 3), 1e-9)
    }

    @Test fun cutUsesPreviousLockAndMedianCameraBearing() {
        val cut = ctx.copy(previousShot = shot.copy(shotNumber = 1), previousLockedSpot = Vec2(0.0, -1.0))
        fun turn(degrees: Double): RuleResult {
            val a = Math.toRadians(degrees)
            return ThirtyDegreeRule.evaluate(cut.copy(poses = g.hold(sin(a), -cos(a))))
        }
        assertEquals(PASS, turn(90.0).verdict)
        assertEquals(PASS, turn(30.0).verdict)
        assertEquals(FAIL, turn(18.0).verdict)
        assertEquals("Camera moved 18.0 degrees from shot 1. Move at least 30 degrees around the subject or change shot size.", turn(18.0).reason)
        assertEquals(UNVERIFIED, ThirtyDegreeRule.evaluate(cut.copy(previousLockedSpot = null)).verdict)
        assertEquals(UNVERIFIED, ThirtyDegreeRule.evaluate(cut.copy(poses = lost)).verdict)
        assertFalse(RuleRegistry.evaluateAll(cut.copy(previousShot = shot.copy(shotSize = ShotSize.WIDE)))
            .any { it.ruleId == ThirtyDegreeRule.id })
    }

    @Test fun liveWindowUsesLatestTwoSecondsAndLatestLineMeasurement() {
        val old = g.hold(z = -5.0, pitch = 0.8)
        val recent = g.hold(pitch = 0.1).map { it.copy(timestampMs = it.timestampMs + 3000) }
        val results = RuleRegistry.evaluateLive(ctx.copy(shot = shot.copy(targetDistanceM = 1.0),
            poses = old + recent, hasPitch = true))
        assertEquals(listOf("line", "pitch", "distance"), results.map { it.ruleId })
        assertTrue(results.all { it.verdict == PASS })
        assertEquals(UNVERIFIED, RuleRegistry.evaluateLive(ctx.copy(poses = lost)).first().verdict)
    }
}
