package com.framelock.core.continuity

import com.framelock.core.model.*
import com.framelock.core.model.Movement.*
import com.framelock.core.model.RuleVerdict.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class PathRuleTest {
    private val g = PoseGenerator
    private val center = Vec2(0.0, 0.0)
    private val setup = ActorSetup(actorA = center, actorB = Vec2(2.0, 0.0)).toSceneSetup()
    private val shot = DemoSceneProvider.cafeScene().shots[1]
    private fun check(move: Movement, poses: List<CameraPose>, path: List<Vec2>? = null) =
        PathRule.evaluate(RuleContext(setup, shot.copy(movement = move, plannedPath = path), poses))

    @Test fun minimumTimeAndTrackingAreBothRequired() {
        for (move in listOf(STATIC, PAN, DOLLY_IN, DOLLY_OUT, ARC)) {
            assertEquals(UNVERIFIED, check(move, g.hold().take(9).map { it.copy(timestampMs = it.timestampMs * 3) }).verdict)
            assertEquals(UNVERIFIED, check(move, g.hold().take(10)).verdict)
            assertEquals(UNVERIFIED, check(move, g.hold().map { it.copy(trackingState = TrackingState.LOST) }).verdict)
        }
        assertEquals(PASS, check(STATIC, g.hold().take(11)).verdict)
        assertFalse(PathRule.applies(shot.copy(movement = TILT)))
    }

    @Test fun staticChecksTotalTravelAndMaximumHeadingExcursion() {
        assertEquals(PASS, check(STATIC, g.hold(noise = 0.001)).verdict)
        assertEquals(PASS, check(STATIC, g.walk(0.10, 0.0)).verdict)
        assertEquals(PASS, check(STATIC, g.pan(0.05)).verdict)
        val bad = check(STATIC, g.walk(0.4, 0.0))
        assertEquals(FAIL, bad.verdict)
        assertEquals("Camera travelled 0.40 m and turned up to 0.00 rad. Allow 0.10 m of travel and 0.05 rad of yaw drift.", bad.reason)
        assertEquals(FAIL, check(STATIC, g.pan(0.06)).verdict)
    }

    @Test fun panWrapsYawAndChecksPeakSpeedAndDrift() {
        assertEquals(PASS, check(PAN, g.pan(0.26, PI - 0.1)).verdict)
        assertEquals(PASS, check(PAN, g.pan(-2.1)).verdict)
        val bad = check(PAN, g.pan(3.0))
        assertEquals(FAIL, bad.verdict)
        assertEquals("Pan covered 3.00 rad, peaked at 1.50 rad/s and drifted 0.00 m. Turn at least 0.26 rad, keep speed within 1.05 rad/s and drift within 0.30 m.", bad.reason)
        assertEquals(FAIL, check(PAN, g.pan(0.25)).verdict)
        assertEquals(FAIL, check(PAN, g.pan(1.0).map { it.copy(x = it.timestampMs / 5000.0) }).verdict)
    }

    @Test fun dollyUsesStartingHeadingAndPolylineCorridor() {
        assertEquals(PASS, check(DOLLY_IN, g.walk(0.25, -0.5)).verdict)
        assertEquals(PASS, check(DOLLY_OUT, g.walk(-0.5, 0.0, PI / 2)).verdict)
        assertEquals(FAIL, check(DOLLY_OUT, g.walk(0.0, -1.0)).verdict)
        val bad = check(DOLLY_IN, g.walk(0.5, -1.0))
        assertEquals(FAIL, bad.verdict)
        assertEquals("Travel along the planned direction was 1.00 m and path deviation reached 0.50 m. Travel at least 0.50 m in the planned direction and stay within 0.25 m of the path.", bad.reason)
        val path = listOf(center, Vec2(0.5, -1.0))
        assertEquals(PASS, check(DOLLY_IN, g.walk(0.5, -1.0), path).verdict)
        assertEquals(FAIL, check(DOLLY_IN, g.walk(0.5, -1.4), path).verdict)
        assertEquals(UNVERIFIED, check(DOLLY_IN, g.walk(0.5, -1.0), listOf(center)).verdict)
    }

    @Test fun arcChecksSweepRadiusAndSteadySpeed() {
        assertEquals(PASS, check(ARC, g.circle(center, -0.52)).verdict)
        assertEquals(PASS, check(ARC, g.circle(center, 1.0, noise = 0.002)).verdict)
        val bad = check(ARC, g.circle(center, 0.3))
        assertEquals(FAIL, bad.verdict)
        assertEquals("Arc swept 0.30 rad with 0.0% radius variation and 0.0% speed variation. Sweep at least 0.52 rad with radius variation within 15% and speed variation within 25%.", bad.reason)
        val circle = g.circle(center, 1.0)
        assertEquals(FAIL, check(ARC, circle.mapIndexed { i, p -> if (i == 0) p.copy(z = -1.3) else p }).verdict)
        assertEquals(FAIL, check(ARC, circle.mapIndexed { i, p -> p.copy(timestampMs = i * i * 10L) }).verdict)
    }
}
