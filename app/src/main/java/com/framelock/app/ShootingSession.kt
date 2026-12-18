package com.framelock.app

import com.framelock.app.ar.ActorPlacement
import com.framelock.app.ar.ArSession
import com.framelock.core.continuity.ContinuityCoordinator
import com.framelock.core.continuity.ScriptParser
import com.framelock.core.model.TakeReview

/** Process-scoped. No Activity references. The paused session preserves the anchors' world
 * frame across Activity restarts. Explicit reset or process death ends this setup. */
internal object ShootingSession {
    val session = ArSession()
    @Volatile var coordinator = ContinuityCoordinator(ScriptParser())
        private set
    val actors = ActorPlacement { coordinator.setActorSetup(it) }
    var testActors = false
    var startedAt = 0L
    var review: TakeReview? = null
    var replayUsed = false
    var standingA = true
    var standingB = true

    fun reset() {
        actors.reset()
        coordinator = ContinuityCoordinator(ScriptParser())
        testActors = false
        review = null
        replayUsed = false
        standingA = true
        standingB = true
    }
}
