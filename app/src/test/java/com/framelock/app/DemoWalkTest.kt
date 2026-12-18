package com.framelock.app

import com.framelock.app.ar.parsePoseCsv
import com.framelock.core.continuity.*
import com.framelock.core.model.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class DemoWalkTest {
    @Test fun bothWalksUseMasterLockAndPublishedLineCheck() {
        val actors = ActorSetup(actorA = Vec2(-1.0, 0.0), actorB = Vec2(1.0, 0.0))
        for (kind in listOf("good", "cross")) {
            val poses = File("src/debug/assets/table_walk_$kind.csv").bufferedReader().use(::parsePoseCsv)
            assertTrue(poses.last().timestampMs - poses.first().timestampMs in 8000L..12000L)
            assertTrue(poses.zipWithNext().all { (a, b) -> b.timestampMs - a.timestampMs in 1L..33L })
            val c = ContinuityCoordinator(ScriptParser())
            c.setActorSetup(actors)
            c.onCameraPose(poses.first())
            assertTrue(c.lockAllFromMaster() is LockResult.Locked)
            assertTrue(c.startTakeRecording())
            val states = poses.map { c.onCameraPose(it); c.liveEvaluation.value!!.state }
            val review = c.stopTakeAndAnalyze(emptyList())!!
            assertFalse(review.lineCheck.inconclusive)
            assertEquals(LineState.SAFE, states.first())
            if (kind == "good") {
                assertTrue(review.lineCheck.passed)
                assertTrue(states.all { it == LineState.SAFE })
                assertTrue(review.crossingEvents.isEmpty())
            } else {
                assertFalse(review.lineCheck.passed)
                val crossing = review.crossingEvents.single()
                assertTrue(crossing.startMs in 4000L..6000L)
                assertTrue(crossing.durationMs >= 2000)
                assertTrue(LineState.APPROACHING_LINE in states.takeWhile { it != LineState.CROSSED_LINE })
                assertTrue(states.takeLast(81).all { it == LineState.CROSSED_LINE })
            }
        }
    }
}
