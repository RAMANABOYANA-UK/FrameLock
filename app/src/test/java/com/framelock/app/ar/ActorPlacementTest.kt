package com.framelock.app.ar

import com.framelock.core.continuity.ContinuityCoordinator
import com.framelock.core.continuity.ScriptParser
import com.framelock.core.model.ActorSetup
import com.framelock.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Test

class ActorPlacementTest {
    @Test fun testActorsPublishTheReplayAxisWithoutAnArSession() {
        val coordinator = ContinuityCoordinator(ScriptParser())
        var calls = 0
        val actors = ActorPlacement {
            calls++
            coordinator.setActorSetup(it)
        }
        val a = Vec2(-1.0, 0.0)
        val b = Vec2(1.0, 0.0)
        actors.placeTestActors()
        assertEquals(1, calls)
        assertEquals(ActorPositions(a, b), actors.positions)
        assertEquals(ActorSetup(actorA = a, actorB = b), coordinator.actorSetup.value)

        actors.reset()
        assertEquals(ActorPositions(), actors.positions)
        actors.placeTestActors()
        assertEquals(2, calls)
    }
}
