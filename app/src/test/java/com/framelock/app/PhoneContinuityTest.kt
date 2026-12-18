package com.framelock.app

import com.framelock.app.ar.parsePoseCsv
import com.framelock.core.continuity.*
import com.framelock.core.model.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PhoneContinuityTest {
    private val actors = ActorSetup(actorA = Vec2(-1.0, 0.0), actorB = Vec2(1.0, 0.0))

    @Test fun jitterAndTrackingGapsCannotConfirmACrossing() {
        val f = CrossingFeedback()
        fun across(ms: Long, d: Double = -0.2) = f.update(LineWarning.RED, ms, d)
        assertEquals(LineWarning.AMBER, across(0, -0.01))
        assertEquals(LineWarning.AMBER, across(300))
        assertEquals(LineWarning.AMBER, across(449))
        assertEquals(LineWarning.GREY, f.update(LineWarning.GREY, 450, null))
        assertEquals(LineWarning.AMBER, across(600))
        assertEquals(LineWarning.RED, across(750))
        assertTrue(f.vibrate)
        assertEquals(LineWarning.RED, across(850, 0.04))
        assertFalse(f.vibrate)
        f.update(LineWarning.GREY, 900, null)
        across(1000)
        assertEquals(LineWarning.RED, across(1150))
        assertFalse(f.vibrate)
        assertEquals(LineWarning.GREEN, f.update(LineWarning.GREEN, 1200, 0.6))
        across(1400)
        across(1600)
        assertTrue(f.vibrate)
    }

    @Test fun timestampedWalksUseActualTransitionsAndRelativeTimes() {
        for (kind in listOf("good", "cross")) {
            val poses = File("src/debug/assets/table_walk_$kind.csv").bufferedReader().use(::parsePoseCsv)
                .map { it.copy(timestampMs = it.timestampMs + 500_000) }
            val c = ContinuityCoordinator(ScriptParser())
            c.setActorSetup(actors)
            c.onCameraPose(poses.first())
            c.lockAllFromMaster()
            assertTrue(c.startTakeRecording())
            val f = CrossingFeedback()
            val timeline = TakeTimeline()
            var pulses = 0
            for (pose in poses) {
                c.onCameraPose(pose)
                val line = c.liveEvaluation.value!!
                val raw = lineWarning(line.state, pose.trackingState)
                timeline.sample(pose, f.update(raw, pose.timestampMs, line.signedDistanceMeters))
                if (f.vibrate) pulses++
            }
            val rows = sensorReviewRows(c.stopTakeAndAnalyze(emptyList())!!, timeline.origin)
            assertTrue(rows.scored.drop(1).all { it.points.isEmpty() })
            if (kind == "good") {
                assertEquals(0, pulses)
                assertEquals(listOf("00:00.000  ·  Legal side"), timeline.events)
            } else {
                assertEquals(1, pulses)
                assertTrue(timeline.events.any { "Approaching" in it })
                assertTrue(timeline.events.last().contains("Sustained crossing"))
                assertTrue(rows.eventLabels.single().startsWith("00:05"))
            }
        }
    }

    @Test fun wideMasterBaselineDoesNotTurnLostTrackingIntoAScore() {
        val review = TakeAnalyzer().analyzeTake(actors, DemoSceneProvider.cafeScene().shots.first(),
            listOf(CameraPose(0L, 0.0, 1.0, 0.0, TrackingState.LOST)), emptyList())
        val rows = sensorReviewRows(review, 0)
        assertNull(rows.scoreLine)
        assertNull(rows.scoreRecommendation)
        assertTrue(rows.headline.startsWith("Not scored"))
        assertTrue(rows.scored.all { it.points.isEmpty() })
    }

    @Test fun recoveryIsTimestampedOnlyWhenObserved() {
        val t = TakeTimeline()
        t.sample(CameraPose(4500, 0.0, 0.0, 0.0, TrackingState.LOST), LineWarning.GREY)
        t.sample(CameraPose(4875, 0.0, 0.0, 0.0), LineWarning.GREEN)
        assertEquals("00:00.375  ·  Legal side", t.events.last())
        assertTrue(t.summary.contains("1/2 tracked"))
    }
}
