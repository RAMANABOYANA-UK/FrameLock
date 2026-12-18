package com.framelock.app

import com.framelock.app.ar.ActorPositions
import com.framelock.core.continuity.DemoSceneProvider
import com.framelock.core.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ScenePlannerTest {
    @Test fun namesAndReferencesSurviveSavingAndReopening() {
        val plan = ScenePlanner.fromScript("INT. PLATFORM - DAY\nAria: Hi.\nJay: Morning.\nAria: Tea?")!!
        assertEquals("PLATFORM - DAY", plan.title)
        assertEquals(listOf("Aria & Jay", "Aria", "Jay"), plan.shots.map { it.subjectName })
        assertEquals(plan, Json.decodeFromString<ScenePlan>(Json.encodeToString(plan)))
        assertNotNull(ScenePlanner.fromScript(DemoSceneProvider.CAFE_SAMPLE_SCRIPT))
        assertNull(ScenePlanner.fromScript("Only one person."))
        assertNull(ScenePlanner.fromScript("A: Hi\nB: Hi\nC: Hi"))
    }

    @Test fun replacingSceneResetsHistoryRenumbersAndRelocksRehearsalOnly() {
        val plan = ScenePlanner.create("Cafe", "One", "Two", ScenePlanner.defaultShots().drop(1))
        assertEquals(listOf(1, 2), plan.shots.map { it.shotNumber })
        for (demo in listOf(true, false)) {
            val session = ShotSession(demo)
            session.place(ActorPositions(Vec2(-1.0, 0.0), Vec2(1.0, 0.0)))
            session.onPose(CameraPose(0, 0.0, 2.0, 0.0))
            session.openPlan(plan)
            assertEquals(demo, session.state.value.hasLock)
            assertEquals("Cafe", session.state.value.scene.title)
            assertEquals(1, session.state.value.shot.shotNumber)
        }
    }
}
