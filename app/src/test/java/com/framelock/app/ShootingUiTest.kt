package com.framelock.app

import com.framelock.core.continuity.DemoSceneProvider
import com.framelock.core.continuity.TakeAnalyzer
import com.framelock.core.model.*
import org.junit.Assert.*
import org.junit.Test

class ShootingUiTest {
    @Test fun allControlCombinations() {
        val flags = listOf(false, true)
        for (locked in flags) for (tracking in listOf(null, *TrackingState.values()))
            for (recording in flags) for (replay in flags) for (index in 0..2) {
                val state = takeButtons(index, 3, locked, tracking, recording, replay)
                assertEquals(locked && !recording && (replay || tracking == TrackingState.TRACKING), state.start)
                assertEquals(recording, state.stop)
                assertEquals(!recording && index > 0, state.previous)
                assertEquals(!recording && index < 2, state.next)
                assertEquals(!recording, state.reset)
                if (!recording && !state.start)
                    assertTrue(takeHint(locked, tracking, recording, replay).isNotBlank())
            }
    }

    @Test fun guidanceAndTrackingColors() {
        val shot = DemoSceneProvider.cafeScene().shots.first()
        val model = shotPanelModel(shot, ShotLibrary["master"])
        assertTrue(model.title.contains("Shot 1"))
        assertTrue(model.steps.startsWith("1."))
        assertEquals("LIVE", model.badge)
        assertEquals(LineWarning.GREEN.color, model.badgeColor(true))
        assertEquals(LineWarning.GREY.color, model.badgeColor(false))
        assertEquals(LineWarning.GREY.color, verdictColor(RuleVerdict.UNVERIFIED))
        for (state in listOf(null, TrackingState.LOST, TrackingState.PAUSED)) {
            assertEquals(LineWarning.GREY, lineWarning(LineState.SAFE, state))
        }
        val guide = shotPanelModel(shot, ShotLibrary["thirds"])
        val reference = shotPanelModel(shot, ShotLibrary["long_exposure"])
        assertEquals("GUIDE", guide.badge)
        assertEquals("REFERENCE", reference.badge)
        assertFalse(guide.live || reference.live)
        assertNotEquals(LineWarning.GREEN.color, guide.badgeColor(true))
        assertEquals(LineWarning.GREY.color, reference.badgeColor(true))
    }

    @Test fun refreshNeverExceedsFivePerSecond() {
        val gate = RefreshGate()
        val draws = (0L..999L).filter { now ->
            val due = gate.delayMs(now) == 0L
            if (due) gate.rendered(now)
            due
        }
        assertEquals(listOf(0L, 200L, 400L, 600L, 800L), draws)
        assertEquals(1L, gate.delayMs(999L))
        assertEquals(0L, gate.delayMs(1500L))
    }

    @Test fun elapsedAndCrossingTimeFormatting() {
        assertEquals("00:00", timerText(-1))
        assertEquals("00:09", timerText(9999))
        assertEquals("01:00.0", timerText(60000, true))
        assertEquals("01:05.2", timerText(65250, true))
        assertEquals("60:01", timerText(3601000))
    }

    private fun take(cross: Boolean = false, lost: Boolean = false, intentional: Boolean = false): TakeReview {
        val shot = DemoSceneProvider.cafeScene().shots[1]
        val actors = ActorSetup(actorA = Vec2(-1.0, 0.0), actorB = Vec2(1.0, 0.0))
        val poses = List(21) { i ->
            CameraPose(i * 100L, 0.0, if (cross && i >= 10) -0.5 else 1.0, 0.0,
                if (lost) TrackingState.LOST else TrackingState.TRACKING)
        }
        return TakeAnalyzer().analyzeTake(actors, shot, poses, emptyList(), intentional)
    }

    @Test fun cleanReviewShowsPointsAndSeparateOptionalAdvice() {
        val review = take()
        val rows = reviewRows(review)
        assertEquals("Keep", rows.scoreRecommendation)
        assertEquals("50/50 pts", rows.scored.first().points)
        assertEquals("Pass", rows.scored.first().label)
        assertFalse(rows.canKeep)
        assertTrue(rows.eventLabels.isEmpty())
        assertTrue(rows.advisory.isNotEmpty())
        assertTrue(rows.advisory.all { it.points.isEmpty() })
        val noAdvice = reviewRows(review.copy(extraChecks = emptyList()))
        assertEquals(rows.scored, noAdvice.scored)
        assertTrue(noAdvice.advisory.isEmpty())
    }

    @Test fun crossingCanBeKeptOnceAndKeepsEventTimestamp() {
        val bad = reviewRows(take(cross = true))
        assertEquals("Retake", bad.scoreRecommendation)
        assertTrue(bad.canKeep)
        assertEquals("0/50 pts", bad.scored.first().points)
        assertEquals("00:01.0 – 00:02.0 · Not marked intentional", bad.eventLabels.single())
        val kept = reviewRows(take(cross = true, intentional = true))
        assertFalse(kept.canKeep)
        assertEquals("50/50 pts", kept.scored.first().points)
        assertEquals("00:01.0 – 00:02.0 · Intentional", kept.eventLabels.single())
    }

    @Test fun allTrackingLostShowsOnlyGreyUnverifiedRows() {
        val review = take(lost = true)
        val rows = reviewRows(review)
        assertTrue((rows.scored + rows.advisory).all {
            it.label == "Not verified" && verdictColor(it.verdict) == LineWarning.GREY.color
        })
        assertEquals(review.lineCheck.reason, rows.scored.first().reason)
        assertEquals(null, rows.scoreRecommendation)
        assertEquals("Retake", rows.retakeAction)
        assertFalse(rows.canKeep)
    }
}
