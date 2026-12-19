package com.framelock.core.continuity

import com.framelock.core.model.*
import org.junit.Assert.*
import org.junit.Test

class ScoreAvailabilityTest {
    private val shot = DemoSceneProvider.cafeScene().shots[2]
    private val actors = ActorSetup(actorA = Vec2(-1.0, 0.0), actorB = Vec2(1.0, 0.0))
    private val poses = List(21) { CameraPose(it * 100L, 0.0, if (it < 10) 1.0 else -1.0, 0.0) }

    private fun assertUnscored(review: TakeReview) {
        assertNull(review.scoreOrNull)
        assertFalse(review.recommendRetake)
        assertEquals("Not scored — none of the 3 published checks could be verified.", review.summaryHeadline)
    }

    @Test fun noAxisAndNoVideoLeaveOnlyAdvisoryEvidence() {
        val solo = SceneSetup(listOf(Subject("a", "A", Vec2(0.0, 0.0))), listOf(NoAxis))
        val gyro = List(21) { MotionSample(it * 100L, 1.0) }
        val review = TakeAnalyzer().analyzeTake(solo, shot, poses, emptyList(), motionSamples = gyro)
        assertTrue(review.extraChecks.any { !it.inconclusive && !it.passed })
        assertUnscored(review)
    }

    @Test fun lostTrackingWithoutVisionIsUnscored() {
        val lost = poses.map { it.copy(trackingState = TrackingState.LOST) }
        assertUnscored(TakeAnalyzer().analyzeTake(actors, shot, lost, emptyList()))
    }

    @Test fun measuredCrossingAloneStillScoresZero() {
        val review = TakeAnalyzer().analyzeTake(actors, shot, poses, emptyList())
        assertEquals(0, review.scoreOrNull)
        assertTrue(review.recommendRetake)
        assertTrue(review.summaryHeadline.contains("Continuity 0/100"))
    }
}
