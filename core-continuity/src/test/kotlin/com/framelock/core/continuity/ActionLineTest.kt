package com.framelock.core.continuity

import com.framelock.core.model.ActorSetup
import com.framelock.core.model.CameraPose
import com.framelock.core.model.LegalSide
import com.framelock.core.model.LineState
import com.framelock.core.model.ScreenDirection
import com.framelock.core.model.ShotAngle
import com.framelock.core.model.ShotPlan
import com.framelock.core.model.ShotSize
import com.framelock.core.model.SubjectFocus
import com.framelock.core.model.TrackingState
import com.framelock.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class ActionLineTest {

    private val defaultSetup = ActorSetup(
        actorAName = "Riya",
        actorA = Vec2(0.0, 0.0),
        actorBName = "Kabir",
        actorB = Vec2(2.0, 0.0)
    )

    private fun shot(
        shotNumber: Int = 1,
        subject: SubjectFocus = SubjectFocus.ACTOR_A,
        legalSide: LegalSide = LegalSide.RIGHT,
        intentionalCross: Boolean = false
    ) = ShotPlan(
        shotNumber = shotNumber,
        title = "Shot $shotNumber",
        shotSize = ShotSize.MEDIUM_CLOSE_UP,
        angle = ShotAngle.EYE_LEVEL,
        subject = subject,
        subjectName = if (subject == SubjectFocus.ACTOR_A) "Riya" else "Kabir",
        expectedEyeline = ActionLine.expectedScreenDirection(legalSide, subject),
        expectedScreenDirection = ActionLine.expectedScreenDirection(legalSide, subject),
        legalSide = legalSide,
        intentionalLineCross = intentionalCross
    )

    @Test
    fun `classifies both sides of the action line accurately`() {
        assertEquals(LegalSide.RIGHT, ActionLine.classifySide(defaultSetup, Vec2(1.0, 1.2)))
        assertEquals(LegalSide.LEFT, ActionLine.classifySide(defaultSetup, Vec2(1.0, -1.2)))
        assertEquals(LegalSide.ON_LINE, ActionLine.classifySide(defaultSetup, Vec2(1.0, 0.005)))
    }

    @Test
    fun `derives expected screen direction per shot and legal side`() {
        assertEquals(
            ScreenDirection.LEFT_TO_RIGHT,
            ActionLine.expectedScreenDirection(LegalSide.RIGHT, SubjectFocus.ACTOR_A)
        )
        assertEquals(
            ScreenDirection.RIGHT_TO_LEFT,
            ActionLine.expectedScreenDirection(LegalSide.RIGHT, SubjectFocus.ACTOR_B)
        )
        assertEquals(
            ScreenDirection.RIGHT_TO_LEFT,
            ActionLine.expectedScreenDirection(LegalSide.LEFT, SubjectFocus.ACTOR_A)
        )
        assertEquals(
            ScreenDirection.LEFT_TO_RIGHT,
            ActionLine.expectedScreenDirection(LegalSide.LEFT, SubjectFocus.ACTOR_B)
        )
        assertEquals(
            ScreenDirection.CENTER,
            ActionLine.expectedScreenDirection(LegalSide.RIGHT, SubjectFocus.BOTH)
        )
    }

    @Test
    fun `warning fires before crossing the line`() {
        val monitor = ActionLineMonitor(
            setup = defaultSetup,
            activeShot = shot(legalSide = LegalSide.RIGHT),
            config = ActionLineConfig(warningThresholdMeters = 0.35, hysteresisMeters = 0.12)
        )

        val safe = monitor.evaluate(CameraPose(100, x = 1.0, z = 1.0, yawRad = 0.0))
        assertEquals(LineState.SAFE, safe.state)

        // Still on legal side (+0.25m), but inside 0.35m pre-line warning margin
        val approaching = monitor.evaluate(CameraPose(200, x = 1.0, z = 0.25, yawRad = 0.0))
        assertEquals(LineState.APPROACHING_LINE, approaching.state)
        assertTrue(approaching.signedDistanceMeters > 0.0)

        // Crosses to illegal side (-0.10m)
        val crossed = monitor.evaluate(CameraPose(300, x = 1.0, z = -0.10, yawRad = 0.0))
        assertEquals(LineState.CROSSED_LINE, crossed.state)
        assertEquals(LegalSide.RIGHT, crossed.moveHintDirection)
    }

    @Test
    fun `hysteresis prevents rapid flipping near the line and warning threshold`() {
        val monitor = ActionLineMonitor(
            setup = defaultSetup,
            activeShot = shot(legalSide = LegalSide.RIGHT),
            config = ActionLineConfig(warningThresholdMeters = 0.35, hysteresisMeters = 0.12)
        )

        // Enter APPROACHING_LINE at 0.30m
        assertEquals(
            LineState.APPROACHING_LINE,
            monitor.evaluate(CameraPose(100, 1.0, 0.30, 0.0)).state
        )
        // Jitter slightly back past 0.35m (to 0.41m < 0.35 + 0.12) -> must remain APPROACHING_LINE
        assertEquals(
            LineState.APPROACHING_LINE,
            monitor.evaluate(CameraPose(133, 1.0, 0.41, 0.0)).state
        )

        // Cross line to -0.04m -> CROSSED_LINE
        assertEquals(
            LineState.CROSSED_LINE,
            monitor.evaluate(CameraPose(166, 1.0, -0.04, 0.0)).state
        )
        // Jitter slightly onto +0.06m (< +0.12m hysteresis) -> must stay CROSSED_LINE, no red/green flicker
        assertEquals(
            LineState.CROSSED_LINE,
            monitor.evaluate(CameraPose(200, 1.0, 0.06, 0.0)).state
        )

        // Walk clearly back to legal side (+0.55m > 0.35 + 0.12) -> SAFE
        assertEquals(
            LineState.SAFE,
            monitor.evaluate(CameraPose(233, 1.0, 0.55, 0.0)).state
        )
    }

    @Test
    fun `noisy pose input near boundary never flickers between safe and crossed`() {
        val monitor = ActionLineMonitor(
            setup = defaultSetup,
            activeShot = shot(legalSide = LegalSide.RIGHT),
            config = ActionLineConfig(warningThresholdMeters = 0.35, hysteresisMeters = 0.15)
        )
        val rng = Random(42)
        // Cross first
        assertEquals(LineState.CROSSED_LINE, monitor.evaluate(CameraPose(0, 1.0, -0.10, 0.0)).state)

        // Simulate +/- 8 cm sensor jitter centered on z = 0.02m (inside 0.15m hysteresis band)
        for (i in 1..100) {
            val noisyZ = 0.02 + (rng.nextDouble() * 0.16 - 0.08) // range [-0.06, +0.10]
            val eval = monitor.evaluate(CameraPose(i * 33L, 1.0, noisyZ, 0.0))
            assertEquals("Flickered on iteration $i at z=$noisyZ", LineState.CROSSED_LINE, eval.state)
        }
    }

    @Test
    fun `rotated setups preserve exact side classification and distance`() {
        val anglesDeg = listOf(45.0, 90.0, 135.0, 180.0, 270.0)
        for (deg in anglesDeg) {
            val rad = Math.toRadians(deg)
            val cosA = cos(rad)
            val sinA = sin(rad)
            fun rotate(p: Vec2) = Vec2(
                x = p.x * cosA - p.z * sinA,
                z = p.x * sinA + p.z * cosA
            )

            val rotatedSetup = ActorSetup(
                actorA = rotate(Vec2(0.0, 0.0)),
                actorB = rotate(Vec2(2.0, 0.0))
            )
            val rightCam = rotate(Vec2(1.0, 1.5))
            val leftCam = rotate(Vec2(1.0, -1.5))

            assertEquals("Failed RIGHT for angle $deg", LegalSide.RIGHT, ActionLine.classifySide(rotatedSetup, rightCam))
            assertEquals("Failed LEFT for angle $deg", LegalSide.LEFT, ActionLine.classifySide(rotatedSetup, leftCam))

            val distRight = ActionLine.signedDistanceToLegalSide(rotatedSetup, rightCam, LegalSide.RIGHT)
            assertNotNull(distRight)
            assertEquals(1.5, distRight!!, 1e-6)
        }
    }

    @Test
    fun `mirrored setup flips side and expected screen direction`() {
        // Mirror by swapping Actor A and Actor B positions (180-degree flipped axis)
        val mirroredSetup = ActorSetup(
            actorA = defaultSetup.actorB,
            actorB = defaultSetup.actorA
        )
        val cam = Vec2(1.0, 1.0)
        assertEquals(LegalSide.RIGHT, ActionLine.classifySide(defaultSetup, cam))
        assertEquals(LegalSide.LEFT, ActionLine.classifySide(mirroredSetup, cam))
    }

    @Test
    fun `very short actor distance is guarded safely without NaN`() {
        val tooClose = ActorSetup(
            actorA = Vec2(1.0, 1.0),
            actorB = Vec2(1.05, 1.05) // ~0.07m < 0.30m minimum
        )
        assertFalse(ActionLine.isValidAxis(tooClose))
        assertNull(ActionLine.signedDistanceFromAxis(tooClose, Vec2(2.0, 2.0)))

        val monitor = ActionLineMonitor(tooClose, shot())
        val eval = monitor.evaluate(CameraPose(100, 2.0, 2.0, 0.0))
        assertEquals(LineState.AXIS_TOO_SHORT, eval.state)
    }

    @Test
    fun `intentional cross override logs cross as deliberate instead of error`() {
        val monitor = ActionLineMonitor(defaultSetup, shot(legalSide = LegalSide.RIGHT))
        monitor.setIntentionalCross(true)

        val eval = monitor.evaluate(CameraPose(100, 1.0, -0.8, 0.0))
        assertEquals(LineState.INTENTIONAL_CROSS, eval.state)
    }

    @Test
    fun `per-shot legal side tracks independently when switching shots`() {
        val monitor = ActionLineMonitor(defaultSetup, shot(shotNumber = 1, legalSide = LegalSide.RIGHT))
        assertEquals(LineState.SAFE, monitor.evaluate(CameraPose(100, 1.0, 1.0, 0.0)).state)

        // Next shot intentionally plans legalSide = LEFT
        monitor.setActiveShot(shot(shotNumber = 2, subject = SubjectFocus.ACTOR_B, legalSide = LegalSide.LEFT))
        val onNewLegalSide = monitor.evaluate(CameraPose(200, 1.0, -1.0, 0.0))
        assertEquals(LineState.SAFE, onNewLegalSide.state)
        assertEquals(ScreenDirection.LEFT_TO_RIGHT, onNewLegalSide.expectedScreenDirection)
    }

    @Test
    fun `tracking loss freezes state and never shows false green`() {
        val monitor = ActionLineMonitor(defaultSetup, shot(legalSide = LegalSide.RIGHT))
        assertEquals(LineState.SAFE, monitor.evaluate(CameraPose(100, 1.0, 1.0, 0.0)).state)

        val lost = monitor.evaluate(
            CameraPose(200, 1.0, 1.0, 0.0, trackingState = TrackingState.LOST)
        )
        assertEquals(LineState.TRACKING_LOST, lost.state)
        assertEquals("Move slowly to regain tracking.", lost.guidanceMessage)
    }
}
