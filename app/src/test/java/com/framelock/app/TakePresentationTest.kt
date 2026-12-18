package com.framelock.app

import com.framelock.app.ar.parsePoseCsv
import com.framelock.core.continuity.*
import com.framelock.core.model.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class TakePresentationTest {
    private val actors = ActorSetup(actorA = Vec2(-1.0, 0.0), actorB = Vec2(1.0, 0.0))

    @Test fun onlyTrackedLockedShotsCanStartAndStopSurvivesTrackingLoss() {
        val good = TrackingState.TRACKING
        assertEquals(TakeButtons(true, false, false, true), takeButtons(0, 3, true, good, false))
        assertEquals(TakeButtons(false, false, true, false), takeButtons(2, 3, false, good, false))
        for (tracking in listOf(null, TrackingState.LOST, TrackingState.PAUSED)) {
            assertFalse(takeButtons(1, 3, true, tracking, false).start)
            assertEquals(TakeButtons(false, true, false, false), takeButtons(1, 3, true, tracking, true))
        }
    }

    @Test fun verdictColorsAreDistinct() {
        assertEquals(LineWarning.GREEN.color, verdictColor(RuleVerdict.PASS))
        assertEquals(LineWarning.RED.color, verdictColor(RuleVerdict.FAIL))
        assertEquals(LineWarning.GREY.color, verdictColor(RuleVerdict.UNVERIFIED))
    }

    @Test fun unlockedAndPausedLineNeverShowsPass() {
        val live = LiveShotPanel()
        val shot = DemoSceneProvider.cafeScene().shots.first()
        val pose = CameraPose(0, 0.0, 1.5, 0.0, pitchRad = 0.1)
        assertEquals(RuleVerdict.UNVERIFIED, live.evaluate(shot, actors, null, pose).first().verdict)
        assertEquals(RuleVerdict.PASS, live.evaluate(shot, actors, pose.position, pose).first().verdict)
        assertTrue(live.evaluate(shot, actors, pose.position, pose.copy(trackingState = TrackingState.PAUSED))
            .all { it.verdict == RuleVerdict.UNVERIFIED })
    }

    @Test fun demoTakesSeparateScoreFromAdviceAndRefreshIntentionalCrossing() {
        for (kind in listOf("good", "cross")) {
            val poses = File("src/debug/assets/table_walk_$kind.csv").bufferedReader().use(::parsePoseCsv)
            val c = ContinuityCoordinator(ScriptParser())
            c.setActorSetup(actors)
            c.onCameraPose(poses.first())
            assertTrue(c.lockAllFromMaster() is LockResult.Locked)
            assertTrue(c.startTakeRecording())
            poses.forEach(c::onCameraPose)
            val review = c.stopTakeAndAnalyze(emptyList())!!
            val rows = reviewRows(review)
            assertEquals(listOf("Line", "Eyeline", "Framing"), rows.scored.map { it.title })
            assertEquals(review.extraChecks.map { it.reason }, rows.advisory.map { it.reason })
            assertTrue(rows.advisory.isNotEmpty())
            assertEquals("Not verified", rows.scored[2].label)
            assertTrue(rows.scored[2].reason.contains(review.framingCheck.reason))
            if (kind == "good") {
                assertEquals("Pass", rows.scored.first().label)
                assertTrue(rows.crossings.isEmpty())
            } else {
                assertEquals("Fail", rows.scored.first().label)
                assertTrue(rows.crossings.single().startsWith("5.250 s"))
                val kept = reviewRows(c.keepLatestTakeAsIntentional(review.shotNumber)!!)
                assertEquals("Pass", kept.scored.first().label)
                assertEquals(rows.crossings, kept.crossings)
            }
        }
    }
}
