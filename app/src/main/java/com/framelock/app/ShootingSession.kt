package com.framelock.app

import com.framelock.app.ar.ActorPlacement
import com.framelock.app.ar.ArSession
import com.framelock.core.continuity.ContinuityCoordinator
import com.framelock.core.continuity.ScriptParser
import com.framelock.core.model.TakeReview
import com.framelock.core.model.ShotType

/** Process-scoped. No Activity references. The paused session preserves the anchors' world
 * frame across Activity restarts. Explicit reset or process death ends this setup. */
internal object ShootingSession {
    val session = ArSession()
    @Volatile var coordinator = ContinuityCoordinator(ScriptParser())
        private set
    val actors = ActorPlacement { coordinator.setActorSetup(it) }
    var mode = SubjectMode.DIALOGUE
        private set
    var testActors = false
    var startedAt = 0L
    var timeline = TakeTimeline()
    var review: TakeReview? = null
    @Volatile var standingA = true
    @Volatile var standingB = true

    fun reset(library: Map<String, ShotType>, next: SubjectMode = mode) {
        mode = next
        actors.configureSingleSubject(if (mode == SubjectMode.SINGLE) ({ coordinator.setSceneSetup(it) }) else null)
        coordinator = ContinuityCoordinator(ScriptParser())
        if (mode == SubjectMode.SINGLE) coordinator.loadScene(singlePlan(library))
        testActors = false
        review = null
        standingA = true
        standingB = true
    }
}
