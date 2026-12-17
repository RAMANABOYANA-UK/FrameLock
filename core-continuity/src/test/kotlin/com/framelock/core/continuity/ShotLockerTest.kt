package com.framelock.core.continuity

import com.framelock.core.model.ActorSetup
import com.framelock.core.model.CameraPose
import com.framelock.core.model.LegalSide
import com.framelock.core.model.LineState
import com.framelock.core.model.ScreenDirection
import com.framelock.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class ShotLockerTest {
    private val setup = ActorSetup("Riya", Vec2(0.0, 0.0), "Kabir", Vec2(2.0, 0.0))
    private val scene = DemoSceneProvider.cafeScene()

    @Test
    fun `each shot keeps the side of its own camera spot`() {
        val a = ShotLocker.lock(scene, 0, setup, Vec2(1.0, 1.5))
        val b = ShotLocker.lock(a.scene, 1, setup, Vec2(1.0, -1.5))
        assertEquals(LegalSide.RIGHT, b.scene.shots[0].legalSide)
        assertEquals(LegalSide.LEFT, b.scene.shots[1].legalSide)
        assertEquals(LockResult.Locked(2, LegalSide.LEFT), b.result)
        assertEquals(ScreenDirection.RIGHT_TO_LEFT, b.scene.shots[1].expectedEyeline)
    }

    @Test
    fun `camera on the line is refused and the scene is unchanged`() {
        val out = ShotLocker.lock(scene, 0, setup, Vec2(1.0, 0.1))
        assertEquals(LockResult.TooCloseToLine, out.result)
        assertSame(scene, out.scene)
    }

    @Test
    fun `master lock gives every shot one side and matching eyelines`() {
        val out = ShotLocker.lockAll(scene, setup, Vec2(1.0, -1.2))
        out.scene.shots.forEach {
            assertEquals(LegalSide.LEFT, it.legalSide)
            assertEquals(ActionLine.expectedScreenDirection(LegalSide.LEFT, it.subject), it.expectedEyeline)
        }
    }

    @Test
    fun `monitor warns per shot using that shot's own side`() {
        val a = ShotLocker.lock(scene, 0, setup, Vec2(1.0, 1.5)).scene
        val locked = ShotLocker.lock(a, 1, setup, Vec2(1.0, -1.5)).scene
        val leftOfLine = CameraPose(0, 1.0, -0.5, 0.0)
        assertEquals(LineState.CROSSED_LINE, ActionLineMonitor(setup, locked.shots[0]).evaluate(leftOfLine).state)
        assertEquals(LineState.SAFE, ActionLineMonitor(setup, locked.shots[1]).evaluate(leftOfLine).state)
    }

    @Test
    fun `no actors returns NeedActors and leaves scene unchanged`() {
        val singleLock = ShotLocker.lock(scene, 0, null, Vec2(1.0, 1.5))
        assertEquals(LockResult.NeedActors, singleLock.result)
        assertSame(scene, singleLock.scene)

        val masterLock = ShotLocker.lockAll(scene, null, Vec2(1.0, 1.5))
        assertEquals(LockResult.NeedActors, masterLock.result)
        assertSame(scene, masterLock.scene)
    }

    @Test
    fun `index 9 returns UnknownShot and leaves scene unchanged`() {
        val out = ShotLocker.lock(scene, 9, setup, Vec2(1.0, 1.5))
        assertEquals(LockResult.UnknownShot, out.result)
        assertSame(scene, out.scene)
    }

    @Test
    fun `setup rotated 37 degrees gives the same side for the same relative camera spot`() {
        val rad = Math.toRadians(37.0)
        val cosA = cos(rad)
        val sinA = sin(rad)
        fun rotate(p: Vec2) = Vec2(
            x = p.x * cosA - p.z * sinA,
            z = p.x * sinA + p.z * cosA
        )

        val rotatedSetup = ActorSetup(
            actorAName = "Riya",
            actorA = rotate(setup.actorA),
            actorBName = "Kabir",
            actorB = rotate(setup.actorB)
        )

        val rightOut = ShotLocker.lock(scene, 0, rotatedSetup, rotate(Vec2(1.0, 1.5)))
        assertEquals(LockResult.Locked(1, LegalSide.RIGHT), rightOut.result)
        assertEquals(LegalSide.RIGHT, rightOut.scene.shots[0].legalSide)

        val leftOut = ShotLocker.lock(scene, 1, rotatedSetup, rotate(Vec2(1.0, -1.5)))
        assertEquals(LockResult.Locked(2, LegalSide.LEFT), leftOut.result)
        assertEquals(LegalSide.LEFT, leftOut.scene.shots[1].legalSide)
    }
}
