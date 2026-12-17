package com.framelock.core.continuity

import com.framelock.core.model.ActorSetup
import com.framelock.core.model.CameraPose
import com.framelock.core.model.FrameVisionObservation
import com.framelock.core.model.ScoreWeights
import com.framelock.core.model.TrackingState
import com.framelock.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TakeAnalyzerTest {

    private val setup = ActorSetup(
        actorAName = "Riya",
        actorA = Vec2(0.0, 0.0),
        actorBName = "Kabir",
        actorB = Vec2(1.8, 0.0)
    )

    private val demoShots = DemoSceneProvider.cafeScene().shots
    private val shot3Kabir = demoShots[2] // Expected: RIGHT side, Kabir looks RIGHT_TO_LEFT (negative yaw)
    private val analyzer = TakeAnalyzer()

    private fun vision(
        yaw: Double,
        n: Int = 4,
        faceHeightRatio: Double = 0.28,
        centerX: Double = 0.50,
        centerY: Double = 0.42
    ): List<FrameVisionObservation> = (0 until n).map { idx ->
        FrameVisionObservation(
            timestampMs = (idx + 1) * 500L,
            faceDetected = true,
            headYawDegrees = yaw,
            faceHeightRatio = faceHeightRatio,
            faceCenterX = centerX,
            faceCenterY = centerY
        )
    }

    @Test
    fun `good take passes all three checks with 100 score`() {
        val poses = (0..10).map { idx ->
            CameraPose(timestampMs = idx * 500L, x = 0.9, z = 1.2, yawRad = 0.0)
        }

        val review = analyzer.analyzeTake(setup, shot3Kabir, poses, vision(-14.0))

        assertTrue(review.lineCheck.passed)
        assertFalse(review.lineCheck.inconclusive)
        assertTrue(review.eyelineCheck.passed)
        assertFalse(review.eyelineCheck.inconclusive)
        assertTrue(review.framingCheck.passed)
        assertEquals(100, review.totalScore)
        assertFalse(review.recommendRetake)
        assertTrue(review.crossingEvents.isEmpty())
    }

    @Test
    fun `deliberately bad take crossing line and reversing eyeline fails with clear reasons`() {
        // Walks from legal side (+1.2) across the table to illegal side (-1.1) for > 150ms
        val poses = listOf(
            CameraPose(0L, 0.9, 1.2, 0.0),
            CameraPose(1000L, 0.9, 0.4, 0.0),
            CameraPose(2000L, 0.9, -0.5, 0.0),
            CameraPose(3000L, 0.9, -1.1, 0.0),
            CameraPose(4000L, 0.9, -0.8, 0.0)
        )

        val review = analyzer.analyzeTake(setup, shot3Kabir, poses, vision(16.0))

        assertFalse(review.lineCheck.passed)
        assertFalse(review.eyelineCheck.passed)
        assertTrue(review.framingCheck.passed)
        assertEquals(20, review.totalScore) // 0 line + 0 eyeline + 20 framing
        assertTrue(review.recommendRetake)
        assertEquals(1, review.crossingEvents.size)
        assertTrue(review.lineCheck.reason.contains("Crossed the 180° line"))
        assertTrue(review.eyelineCheck.reason.contains("Eyeline mismatch"))
    }

    @Test
    fun `intentional cross override keeps line check passing and logs crossing event`() {
        val poses = listOf(
            CameraPose(0L, 0.9, 1.0, 0.0),
            CameraPose(1500L, 0.9, -1.0, 0.0),
            CameraPose(1800L, 0.9, -1.1, 0.0)
        )

        val review = analyzer.analyzeTake(
            setup = setup,
            shot = shot3Kabir,
            poseLog = poses,
            visionObservations = vision(-12.0),
            intentionalCrossOverride = true
        )

        assertTrue(review.intentionalCross)
        assertTrue(review.lineCheck.passed)
        assertEquals(100, review.totalScore)
        assertFalse(review.recommendRetake)
        assertEquals(1, review.crossingEvents.size)
    }

    @Test
    fun `framing mismatch reduces score by published framing weight with explainable reason`() {
        val poses = listOf(CameraPose(0L, 0.9, 1.2, 0.0))
        // Face height 0.07 is too small for MEDIUM_CLOSE_UP (0.18..0.45)
        val review = TakeAnalyzer(
            TakeAnalysisConfig(weights = ScoreWeights(lineWeight = 50, eyelineWeight = 30, framingWeight = 20))
        ).analyzeTake(setup, shot3Kabir, poses, vision(yaw = -11.0, faceHeightRatio = 0.07))

        assertTrue(review.lineCheck.passed)
        assertTrue(review.eyelineCheck.passed)
        assertFalse(review.framingCheck.passed)
        assertEquals(80, review.totalScore)
        assertTrue(review.framingCheck.reason.contains("too small"))
    }

    @Test
    fun `all tracking lost poses mark line check inconclusive and recommend retake`() {
        val lostPoses = listOf(
            CameraPose(0L, 0.9, 1.0, 0.0, TrackingState.LOST),
            CameraPose(1000L, 0.9, 1.0, 0.0, TrackingState.PAUSED)
        )

        val review = analyzer.analyzeTake(setup, shot3Kabir, lostPoses, vision(-12.0))

        assertFalse(review.lineCheck.passed)
        assertTrue(review.lineCheck.inconclusive)
        assertTrue(review.recommendRetake)
        assertEquals(100, review.totalScore) // Re-based on verified eyeline (30) + framing (20)
        assertTrue(review.summaryHeadline.contains("180° line not verified"))
        assertFalse(review.summaryHeadline.contains("Good take"))
    }

    @Test
    fun `single glitch sample at -0_3m gives a pass`() {
        val poses = listOf(
            CameraPose(0L, 0.9, 1.0, 0.0),
            CameraPose(100L, 0.9, 1.0, 0.0),
            CameraPose(200L, 0.9, -0.30, 0.0), // single-frame glitch
            CameraPose(300L, 0.9, 1.0, 0.0),
            CameraPose(400L, 0.9, 1.0, 0.0)
        )

        val review = analyzer.analyzeTake(setup, shot3Kabir, poses, vision(-12.0))
        assertTrue(review.lineCheck.passed)
        assertTrue(review.crossingEvents.isEmpty())
        assertEquals(100, review.totalScore)
    }

    @Test
    fun `40 percent tracked take is inconclusive and recommends a retake`() {
        val poses = listOf(
            CameraPose(0L, 0.9, 1.0, 0.0, TrackingState.TRACKING),
            CameraPose(100L, 0.9, 1.0, 0.0, TrackingState.TRACKING),
            CameraPose(200L, 0.9, 1.0, 0.0, TrackingState.LOST),
            CameraPose(300L, 0.9, 1.0, 0.0, TrackingState.LOST),
            CameraPose(400L, 0.9, 1.0, 0.0, TrackingState.LOST)
        )

        val review = analyzer.analyzeTake(setup, shot3Kabir, poses, vision(-12.0))
        assertFalse(review.lineCheck.passed)
        assertTrue(review.lineCheck.inconclusive)
        assertTrue(review.recommendRetake)
        assertTrue(review.lineCheck.reason.contains("60%"))
        assertTrue(review.summaryHeadline.contains("180° line not verified"))
    }

    @Test
    fun `median of -12 -12 -12 +40 still reads RIGHT_TO_LEFT`() {
        val poses = listOf(CameraPose(0L, 0.9, 1.2, 0.0), CameraPose(200L, 0.9, 1.2, 0.0))
        val yaws = listOf(-12.0, -12.0, -12.0, 40.0)
        val observations = yaws.mapIndexed { idx, yaw ->
            FrameVisionObservation(
                timestampMs = (idx + 1) * 500L,
                faceDetected = true,
                headYawDegrees = yaw,
                faceHeightRatio = 0.28,
                faceCenterX = 0.50,
                faceCenterY = 0.42
            )
        }

        val review = analyzer.analyzeTake(setup, shot3Kabir, poses, observations)
        assertTrue(review.eyelineCheck.passed)
        assertEquals(100, review.totalScore)
    }

    @Test
    fun `two face samples give inconclusive eyeline with score re-based to other two checks`() {
        val poses = listOf(CameraPose(0L, 0.9, 1.2, 0.0), CameraPose(200L, 0.9, 1.2, 0.0))
        val review = analyzer.analyzeTake(setup, shot3Kabir, poses, vision(yaw = -12.0, n = 2))

        assertTrue(review.lineCheck.passed)
        assertFalse(review.eyelineCheck.passed)
        assertTrue(review.eyelineCheck.inconclusive)
        assertTrue(review.framingCheck.passed)
        assertEquals(100, review.totalScore) // Re-based over line (50) + framing (20) = 70/70
        assertFalse(review.recommendRetake)
        assertEquals("Continuity 100/100 · Eyeline not verified", review.summaryHeadline)
        assertFalse(review.summaryHeadline.contains("Retake"))
    }

    @Test
    fun `no face on non-wide shot marks framing inconclusive and leaves it out of score`() {
        val poses = listOf(CameraPose(0L, 0.9, 1.2, 0.0), CameraPose(200L, 0.9, 1.2, 0.0))
        val observations = (0..3).map { idx ->
            FrameVisionObservation(
                timestampMs = (idx + 1) * 500L,
                faceDetected = true,
                headYawDegrees = -12.0,
                faceHeightRatio = null,
                faceCenterX = null,
                faceCenterY = null
            )
        }

        val review = analyzer.analyzeTake(setup, shot3Kabir, poses, observations)

        assertTrue(review.lineCheck.passed)
        assertTrue(review.eyelineCheck.passed)
        assertFalse(review.framingCheck.passed)
        assertTrue(review.framingCheck.inconclusive)
        assertEquals(100, review.totalScore)
        assertFalse(review.recommendRetake)
        assertEquals("Continuity 100/100 · Framing not verified", review.summaryHeadline)
    }

    @Test
    fun `camera at -0_01m gives a pass inside crossing tolerance`() {
        val poses = listOf(
            CameraPose(0L, 0.9, -0.01, 0.0),
            CameraPose(200L, 0.9, -0.01, 0.0),
            CameraPose(400L, 0.9, -0.01, 0.0)
        )

        val review = analyzer.analyzeTake(setup, shot3Kabir, poses, vision(-12.0))
        assertTrue(review.lineCheck.passed)
        assertTrue(review.crossingEvents.isEmpty())
        assertEquals(100, review.totalScore)
    }
}
