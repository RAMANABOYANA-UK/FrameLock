package com.framelock.app

import com.framelock.core.continuity.DemoSceneProvider
import com.framelock.core.continuity.TakeAnalyzer
import com.framelock.core.model.*
import org.junit.Assert.*
import org.junit.Test

class ReviewScoreTest {
    private val shot = DemoSceneProvider.cafeScene().shots[2]
    private val solo = SceneSetup(listOf(Subject("a", "A", Vec2(0.0, 0.0))), listOf(NoAxis))
    private val review = TakeAnalyzer().analyzeTake(solo, shot, emptyList(), emptyList())

    @Test fun unscoredReviewHidesLegacyZeroAndRecommendation() {
        val rows = reviewRows(review.copy(summaryHeadline = "Continuity 0/100 · Retake?", recommendRetake = true))
        assertEquals("Not scored — none of the 3 published checks could be verified.", rows.headline)
        assertNull(rows.scoreLine)
        assertNull(rows.scoreRecommendation)
        assertTrue(rows.scored.all { it.points.isEmpty() })
        assertEquals(listOf("Not applicable", "Not verified", "Not verified"), rows.scored.map { it.label })
    }

    @Test fun measuredZeroShowsScoreAndRecommendation() {
        val failed = review.framingCheck.copy(inconclusive = false, passed = false, weight = 20, earnedPoints = 0)
        val rows = reviewRows(review.copy(framingCheck = failed, recommendRetake = true))
        assertEquals("Score  0/100  ·  Retake", rows.scoreLine)
    }
}
