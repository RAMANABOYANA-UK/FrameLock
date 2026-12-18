package com.framelock.core.continuity

import com.framelock.core.model.ActorSetup
import com.framelock.core.model.LegalSide
import com.framelock.core.model.ScenePlan
import com.framelock.core.model.ShotPlan
import com.framelock.core.model.Vec2

sealed interface LockResult {
    data class LockedWithoutAxis(val shotNumber: Int) : LockResult
    data class Locked(val shotNumber: Int, val side: LegalSide) : LockResult
    data object NeedActors : LockResult        // UI: "Mark both actors first"
    data object TooCloseToLine : LockResult    // UI: "Stand at least 25 cm away from the line"
    data object NoTracking : LockResult        // UI: "Move slowly until AR tracking locks on"
    data object Busy : LockResult              // UI: "Stop recording before locking or changing sides"
    data object UnknownShot : LockResult
}

data class LockOutcome(val scene: ScenePlan, val result: LockResult)

fun ShotPlan.withLegalSide(side: LegalSide): ShotPlan {
    val dir = ActionLine.expectedScreenDirection(side, subject)
    return copy(legalSide = side, expectedEyeline = dir, expectedScreenDirection = dir)
}

object ShotLocker {

    /** Locks ONE shot from the camera spot where it will be filmed. */
    fun lock(scene: ScenePlan, shotIndex: Int, setup: ActorSetup?, cameraPos: Vec2): LockOutcome {
        if (shotIndex !in scene.shots.indices) return LockOutcome(scene, LockResult.UnknownShot)
        if (setup == null || !ActionLine.isValidAxis(setup)) return LockOutcome(scene, LockResult.NeedActors)
        val side = ActionLine.legalSideFor(setup, cameraPos)
            ?: return LockOutcome(scene, LockResult.TooCloseToLine)
        val shots = scene.shots.toMutableList()
        shots[shotIndex] = shots[shotIndex].withLegalSide(side)
        return LockOutcome(
            scene.copy(shots = shots),
            LockResult.Locked(shots[shotIndex].shotNumber, side)
        )
    }

    /** Master camera spot sets the side for EVERY shot. */
    fun lockAll(scene: ScenePlan, setup: ActorSetup?, masterPos: Vec2): LockOutcome {
        if (setup == null || !ActionLine.isValidAxis(setup)) return LockOutcome(scene, LockResult.NeedActors)
        val side = ActionLine.legalSideFor(setup, masterPos)
            ?: return LockOutcome(scene, LockResult.TooCloseToLine)
        val shots = scene.shots.map { it.withLegalSide(side) }
        return LockOutcome(scene.copy(shots = shots), LockResult.Locked(0, side))
    }
}
