package com.framelock.app

import com.framelock.app.ar.ActorPositions
import com.framelock.app.ar.parsePoseCsv
import com.framelock.core.continuity.LockResult
import com.framelock.core.model.CameraPose
import com.framelock.core.model.FrameVisionObservation
import com.framelock.core.model.TrackingState
import com.framelock.core.model.Vec2
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ShotSessionTest {
    private val walk = File("src/main/assets/table_walk.csv").bufferedReader().use(::parsePoseCsv)
    private val marks = ActorPositions(Vec2(-1.0, 0.0), Vec2(1.0, 0.0))

    private fun prepared() = ShotSession(rehearsal = true).apply {
        place(marks)
        onPose(walk.first())
        assertTrue(lock(all = true) is LockResult.Locked)
    }

    private suspend fun ShotSession.record(path: List<CameraPose>) {
        onPose(path.first())
        assertTrue(start())
        path.drop(1).forEach(::onPose)
        assertTrue(finish())
        assertFalse(finish())
    }

    @Test fun estimatedMarksCannotLockUntilRefined() {
        val session = ShotSession(false)
        session.onPose(walk.first())
        session.place(marks.copy(refining = true))
        assertEquals(LockResult.NeedActors, session.lock(true))
        session.place(marks)
        assertTrue(session.lock(true) is LockResult.Locked)
    }

    @Test fun savedPathReopensAfterRestart() = runBlocking {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        val session = prepared()
        session.record(walk)
        val take = session.state.value.takes.single()
        TakeArchive(dir).save(take)
        val reopened = TakeArchive(dir)
        val restored = reopened.read(reopened.files().single())
        assertEquals(take, restored)
        assertEquals(take.durationMs, restored.durationMs)
        reopened.files().single().delete()
        dir.delete()
        Unit
    }

    @Test fun replayAndRetakeUseActualAnalyzerAndIndependentPaths() = runBlocking {
        val session = prepared()
        session.record(walk)
        val take = session.state.value.takes.single()
        assertEquals(9300L, take.durationMs)
        assertEquals(50, take.review.totalScore)
        assertTrue(take.review.recommendRetake)
        assertEquals(4800L, take.review.crossingEvents.single().startMs)
        assertEquals(walk.first(), take.poseAt(-.2f))
        assertEquals(walk[15], take.poseAt(.5f))
        assertEquals(walk.last(), take.poseAt(1.2f))
        val corrected = safeReturnPath(walk)
        assertTrue(corrected.zipWithNext().all { (a, b) -> b.timestampMs > a.timestampMs })
        assertEquals(walk.first().position, corrected.last().position)
        session.record(corrected)
        val second = session.state.value.takes.last()
        assertEquals(2, second.number)
        assertEquals(100, second.review.totalScore)
        assertTrue(second.review.crossingEvents.isEmpty())
        assertFalse(second.review.recommendRetake)
        session.keepIntentional(0)
        assertEquals(take, session.state.value.takes.first())
        assertFalse(session.state.value.takes.last().review.intentionalCross)
    }

    @Test fun changingShotsPreservesIndependentHistoryAndReevaluation() = runBlocking {
        val session = prepared()
        session.record(walk)
        session.select(1)
        session.record(walk)
        val second = session.state.value.takes.last()
        assertEquals(1, second.number)
        assertTrue(second.review.eyelineCheck.inconclusive)
        assertTrue(second.review.framingCheck.inconclusive)
        session.keepIntentional(0)
        val first = session.state.value.takes.first()
        assertEquals(100, first.review.totalScore)
        assertTrue(first.review.intentionalCross)
        assertEquals(1, first.review.crossingEvents.size)
        assertEquals(second, session.state.value.takes.last())
        assertFalse(session.state.value.shot.intentionalLineCross)
    }

    @Test fun sampledFramesReachTheSingleSubjectReview() = runBlocking {
        val session = prepared()
        session.select(1)
        assertTrue(session.start())
        walk.drop(1).forEach(session::onPose)
        assertTrue(session.finish {
            List(4) { FrameVisionObservation(it * 500L, true, 15.0, .27, .51, .49) }
        })
        val take = session.state.value.takes.single()
        assertEquals(4, take.framesChecked)
        assertTrue(take.review.framingCheck.passed)
        assertTrue(take.review.eyelineCheck.passed)
        session.keepIntentional(0)
        assertEquals(100, session.state.value.takes.single().review.totalScore)
    }

    @Test fun trackingLossClearsSafeStateAndBlocksStaleLocks() {
        val session = prepared()
        assertEquals(LineWarning.GREEN, session.state.value.warning)
        session.loseTracking()
        assertEquals(LineWarning.GREY, session.state.value.warning)
        assertFalse(session.start())
        assertEquals(LockResult.NoTracking, session.lock(all = false))
        session.onPose(walk[1].copy(trackingState = TrackingState.PAUSED))
        assertEquals(LineWarning.GREY, session.state.value.warning)
        assertFalse(session.start())
        session.onPose(walk[2])
        assertEquals(LineWarning.GREEN, session.state.value.warning)
    }

    @Test fun recordingFreezesShotLocksAndPlannedCrossSetting() = runBlocking {
        val session = prepared()
        session.intentional(true)
        assertTrue(session.start())
        assertFalse(session.start())
        session.reset()
        session.intentional(false)
        session.select(2)
        assertEquals(LockResult.Busy, session.lock(all = true))
        walk.drop(1).forEach(session::onPose)
        assertEquals(0, session.state.value.shotIndex)
        assertEquals(LineWarning.PLANNED, session.state.value.warning)
        assertTrue(session.finish())
        assertTrue(session.state.value.takes.single().review.intentionalCross)
        session.reset()
        assertTrue(session.state.value.takes.isEmpty())
        assertTrue(session.state.value.locked.isEmpty())
        assertNull(session.state.value.actors.a)
    }

    @Test fun liveMarksAndTrackingAreRequiredBeforeRecording() {
        val session = ShotSession(rehearsal = false)
        session.onPose(walk.first())
        session.place(marks.copy(b = null))
        assertEquals(LockResult.NeedActors, session.lock(all = true))
        assertFalse(session.start())
        session.place(marks)
        session.onPose(walk[15])
        assertEquals(LockResult.TooCloseToLine, session.lock(all = true))
        session.onPose(walk.first())
        assertTrue(session.lock(all = false) is LockResult.Locked)
        session.select(2)
        assertFalse(session.start())
        assertTrue(session.lock(all = true) is LockResult.Locked)
        assertEquals(setOf(1, 2, 3), session.state.value.locked)
        assertTrue(session.start())
    }
}
