package com.framelock.core.continuity

import com.framelock.core.model.ActorSetup
import com.framelock.core.model.CameraPose
import com.framelock.core.model.FrameVisionObservation
import com.framelock.core.model.LegalSide
import com.framelock.core.model.LineState
import com.framelock.core.model.TrackingState
import com.framelock.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class ContinuityCoordinatorTest {

    private val setup = ActorSetup("Riya", Vec2(0.0, 0.0), "Kabir", Vec2(2.0, 0.0))

    @Test
    fun `unlocked shot has null live evaluation and startTakeRecording returns false`() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        coordinator.setActorSetup(setup)

        // Even with poses on LEFT side, unlocked shot must NOT run against placeholder RIGHT
        coordinator.onCameraPose(CameraPose(100, 1.0, -1.5, 0.0))
        assertNull(coordinator.liveEvaluation.value)
        assertFalse(coordinator.startTakeRecording())
        assertNull(coordinator.recordingShotNumber.value)
    }

    @Test
    fun `re-marking actors clears lockedSpots and live evaluation`() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        coordinator.setActorSetup(setup)
        assertEquals(LockResult.Locked(0, LegalSide.RIGHT), coordinator.lockAllFromMaster(Vec2(1.0, 1.5)))
        coordinator.onCameraPose(CameraPose(100, 1.0, 1.5, 0.0))
        assertNotNull(coordinator.liveEvaluation.value)
        assertEquals(3, coordinator.lockedSpots.value.size)

        // Move actors -> old locks must clear so unlocked shots wait for fresh Lock
        coordinator.setActorSetup(ActorSetup("Riya", Vec2(0.0, 0.5), "Kabir", Vec2(2.0, 0.5)))
        assertTrue(coordinator.lockedSpots.value.isEmpty())
        assertNull(coordinator.liveEvaluation.value)
        assertFalse(coordinator.startTakeRecording())
    }

    @Test
    fun `selectShot returns false and is ignored while recording`() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        coordinator.setActorSetup(setup)
        coordinator.lockAllFromMaster(Vec2(1.0, 1.5))

        assertTrue(coordinator.startTakeRecording(0))
        assertFalse(coordinator.startTakeRecording(0)) // double start ignored
        assertFalse(coordinator.selectShot(1))
        assertEquals(0, coordinator.activeShotIndex.value)
        assertEquals(1, coordinator.recordingShotNumber.value)
    }

    @Test
    fun `lockShot, lockAllFromMaster, and setIntentionalCross are blocked while recording`() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        coordinator.setActorSetup(setup)
        assertEquals(LockResult.Locked(0, LegalSide.RIGHT), coordinator.lockAllFromMaster(Vec2(1.0, 1.5)))

        assertTrue(coordinator.startTakeRecording(0))
        assertEquals(LockResult.Busy, coordinator.lockShot(0, Vec2(1.0, -1.5)))
        assertEquals(LockResult.Busy, coordinator.lockAllFromMaster(Vec2(1.0, -1.5)))
        assertFalse(coordinator.setIntentionalCross(true, 0))
        assertEquals(LegalSide.RIGHT, coordinator.scenePlan.value.shots[0].legalSide)
        assertFalse(coordinator.scenePlan.value.shots[0].intentionalLineCross)
    }

    @Test
    fun `second Stop returns null and adds no duplicate review`() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        coordinator.setActorSetup(setup)
        coordinator.lockShot(0, Vec2(1.0, 1.5))

        assertTrue(coordinator.startTakeRecording())
        coordinator.onCameraPose(CameraPose(100, 1.0, 1.5, 0.0))
        val firstReview = coordinator.stopTakeAndAnalyze(emptyList())
        assertNotNull(firstReview)

        val secondReview = coordinator.stopTakeAndAnalyze(emptyList())
        assertNull(secondReview)
        assertEquals(1, coordinator.reviewsForShot(1).size)
    }

    @Test
    fun `lockShot without tracked pose returns NoTracking`() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        coordinator.setActorSetup(setup)

        assertEquals(LockResult.NoTracking, coordinator.lockShot(0))
        assertEquals(LockResult.NoTracking, coordinator.lockAllFromMaster())

        coordinator.onCameraPose(CameraPose(100, 1.0, 1.5, 0.0, TrackingState.LOST))
        assertEquals(LockResult.NoTracking, coordinator.lockShot(0))
    }

    @Test
    fun `each shot owns its own locked spot, legal side, monitor, and take review list`() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        coordinator.setActorSetup(setup)

        assertEquals(LockResult.Locked(1, LegalSide.RIGHT), coordinator.lockShot(0, Vec2(1.0, 1.5)))
        assertEquals(LockResult.Locked(2, LegalSide.LEFT), coordinator.lockShot(1, Vec2(1.0, -1.5)))

        assertEquals(Vec2(1.0, 1.5), coordinator.lockedSpotForShot(1))
        assertEquals(Vec2(1.0, -1.5), coordinator.lockedSpotForShot(2))
        assertEquals(LegalSide.RIGHT, coordinator.scenePlan.value.shots[0].legalSide)
        assertEquals(LegalSide.LEFT, coordinator.scenePlan.value.shots[1].legalSide)

        assertTrue(coordinator.selectShot(0))
        assertTrue(coordinator.startTakeRecording())
        coordinator.onCameraPose(CameraPose(100, 1.0, 1.4, 0.0))
        val shot1Review = coordinator.stopTakeAndAnalyze(emptyList())!!
        assertTrue(shot1Review.lineCheck.passed)

        assertTrue(coordinator.selectShot(1))
        assertTrue(coordinator.startTakeRecording())
        coordinator.onCameraPose(CameraPose(200, 1.0, 1.4, 0.0))
        coordinator.onCameraPose(CameraPose(400, 1.0, 1.4, 0.0))
        val shot2Take1 = coordinator.stopTakeAndAnalyze(
            listOf(
                FrameVisionObservation(200, true, headYawDegrees = -12.0, faceHeightRatio = 0.25, faceCenterX = 0.5, faceCenterY = 0.45),
                FrameVisionObservation(400, true, headYawDegrees = -12.0, faceHeightRatio = 0.25, faceCenterX = 0.5, faceCenterY = 0.45),
                FrameVisionObservation(600, true, headYawDegrees = -12.0, faceHeightRatio = 0.25, faceCenterX = 0.5, faceCenterY = 0.45)
            )
        )!!
        assertFalse(shot2Take1.lineCheck.passed)

        assertTrue(coordinator.startTakeRecording())
        coordinator.onCameraPose(CameraPose(300, 1.0, -1.4, 0.0))
        coordinator.onCameraPose(CameraPose(500, 1.0, -1.4, 0.0))
        val shot2Take2 = coordinator.stopTakeAndAnalyze(
            listOf(
                FrameVisionObservation(300, true, headYawDegrees = -12.0, faceHeightRatio = 0.25, faceCenterX = 0.5, faceCenterY = 0.45),
                FrameVisionObservation(500, true, headYawDegrees = -12.0, faceHeightRatio = 0.25, faceCenterX = 0.5, faceCenterY = 0.45),
                FrameVisionObservation(700, true, headYawDegrees = -12.0, faceHeightRatio = 0.25, faceCenterX = 0.5, faceCenterY = 0.45)
            )
        )!!
        assertTrue(shot2Take2.lineCheck.passed)

        assertEquals(1, coordinator.reviewsForShot(1).size)
        assertEquals(2, coordinator.reviewsForShot(2).size)
        assertFalse(coordinator.reviewsForShot(2)[0].lineCheck.passed)
        assertTrue(coordinator.reviewsForShot(2)[1].lineCheck.passed)
    }

    @Test
    fun `master lock sets all shots and individual shot re-lock overrides only that shot`() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        coordinator.setActorSetup(setup)

        assertEquals(LockResult.Locked(0, LegalSide.LEFT), coordinator.lockAllFromMaster(Vec2(1.0, -1.2)))
        coordinator.scenePlan.value.shots.forEach {
            assertEquals(LegalSide.LEFT, it.legalSide)
        }

        assertEquals(LockResult.Locked(3, LegalSide.RIGHT), coordinator.lockShot(2, Vec2(1.0, 1.2)))
        assertEquals(LegalSide.LEFT, coordinator.scenePlan.value.shots[0].legalSide)
        assertEquals(LegalSide.LEFT, coordinator.scenePlan.value.shots[1].legalSide)
        assertEquals(LegalSide.RIGHT, coordinator.scenePlan.value.shots[2].legalSide)
    }

    @Test
    fun `switching shots preserves each shot's independent monitor hysteresis`() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        coordinator.setActorSetup(setup)
        coordinator.lockShot(0, Vec2(1.0, 1.5)) // RIGHT
        coordinator.lockShot(1, Vec2(1.0, -1.5)) // LEFT

        assertTrue(coordinator.selectShot(0))
        coordinator.onCameraPose(CameraPose(100, 1.0, -0.5, 0.0))
        assertEquals(LineState.CROSSED_LINE, coordinator.liveEvaluation.value?.state)

        assertTrue(coordinator.selectShot(1))
        assertEquals(LineState.SAFE, coordinator.liveEvaluation.value?.state)
    }

    @Test
    fun `keepLatestTakeAsIntentional updates latest review without penalty`() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        coordinator.setActorSetup(setup)
        coordinator.lockShot(2, Vec2(1.0, 1.5)) // Shot 3 RIGHT
        assertTrue(coordinator.selectShot(2))

        assertTrue(coordinator.startTakeRecording())
        coordinator.onCameraPose(CameraPose(100, 1.0, -1.0, 0.0))
        coordinator.onCameraPose(CameraPose(350, 1.0, -1.0, 0.0))
        val initial = coordinator.stopTakeAndAnalyze(
            listOf(
                FrameVisionObservation(100, true, headYawDegrees = -14.0, faceHeightRatio = 0.25, faceCenterX = 0.5, faceCenterY = 0.45),
                FrameVisionObservation(350, true, headYawDegrees = -14.0, faceHeightRatio = 0.25, faceCenterX = 0.5, faceCenterY = 0.45),
                FrameVisionObservation(600, true, headYawDegrees = -14.0, faceHeightRatio = 0.25, faceCenterX = 0.5, faceCenterY = 0.45)
            )
        )!!
        assertFalse(initial.lineCheck.passed)

        val updated = coordinator.keepLatestTakeAsIntentional(3)!!
        assertTrue(updated.intentionalCross)
        assertTrue(updated.lineCheck.passed)
        assertEquals(1, coordinator.reviewsForShot(3).size)
        assertTrue(coordinator.reviewsForShot(3).first().lineCheck.passed)
    }

    @Test
    fun `concurrent ARCore poses and UI actions never crash or throw ConcurrentModificationException`() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        coordinator.setActorSetup(setup)
        coordinator.lockAllFromMaster(Vec2(1.0, 1.5))

        val errorRef = AtomicReference<Throwable?>(null)
        val startLatch = CountDownLatch(1)
        val doneLatch = CountDownLatch(2)
        val pool = Executors.newFixedThreadPool(2)

        pool.submit {
            try {
                startLatch.await()
                for (i in 1..1500) {
                    val z = if (i % 20 < 10) 1.0 else -0.8
                    coordinator.onCameraPose(CameraPose(i.toLong(), 1.0, z, 0.0))
                }
            } catch (t: Throwable) {
                errorRef.compareAndSet(null, t)
            } finally {
                doneLatch.countDown()
            }
        }

        pool.submit {
            try {
                startLatch.await()
                for (i in 1..150) {
                    coordinator.selectShot(i % 3)
                    coordinator.startTakeRecording()
                    coordinator.setIntentionalCross(i % 2 == 0)
                    coordinator.stopTakeAndAnalyze(emptyList())
                }
            } catch (t: Throwable) {
                errorRef.compareAndSet(null, t)
            } finally {
                doneLatch.countDown()
            }
        }

        startLatch.countDown()
        assertTrue(doneLatch.await(10, TimeUnit.SECONDS))
        pool.shutdownNow()
        assertEquals(null, errorRef.get())
    }
}
