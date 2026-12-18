package com.framelock.app

import com.framelock.core.model.*
import org.junit.Assert.*
import org.junit.Test

class CreativeRecipesTest {
    @Test fun recipesCoverDemonstrations() {
        assertEquals(8, recipes.size)
        assertTrue(recipes.keys.all { ShotLibrary[it] != null })
        assertTrue(recipes.values.all { it.prepare.isNotBlank() && it.movement.isNotBlank() })
    }
    @Test fun workflowAndRetake() {
        val flow = CoachFlow()
        assertEquals(CoachStage.PREPARE, flow.advance())
        assertEquals(CoachStage.POSITION, flow.advance())
        assertEquals(CoachStage.READY, flow.advance())
        flow.retake()
        assertEquals(CoachStage.PREPARE, flow.stage)
    }
    @Test fun guidanceRequiresVerifiedFailure() {
        val line = RuleResult("line", 1, RuleVerdict.FAIL, "0.2")
        val shake = RuleResult("shake", 1, RuleVerdict.FAIL, "0.8")
        assertEquals("Return to the original side of the conversation.", guidance(listOf(shake,line), "Continue"))
        assertEquals("Continue", guidance(listOf(line.copy(verdict = RuleVerdict.UNVERIFIED)), "Continue"))
    }
    @Test fun shotBrowserFiltersByCategoryDifficultyGuidanceAndPlainLanguageSearch() {
        val shots = ShotLibrary.load()
        assertEquals(listOf("pan"), filterShots(shots, "turn your phone", ShotCategory.MOVEMENT, "Beginner", "Live guided").map { it.id })
        assertTrue(filterShots(shots, "", null, "All levels", "Learn only").isNotEmpty())
        assertTrue(filterShots(shots, "not a real shot", null, "All levels", "Any guidance").isEmpty())
    }
    @Test fun interruptedPracticeCannotComplete() {
        val progress = PracticeProgress()
        val shot = ShotLibrary["pan"]!!.defaults
        val scene = SceneSetup(emptyList())
        assertFalse(progress.complete(shot, scene))
        for (i in 0..20) progress.sample(CameraPose(i * 100L, 0.0, 0.0, i * 0.02))
        assertTrue(progress.complete(shot, scene))
        progress.sample(CameraPose(2100, 0.0, 0.0, 0.4, TrackingState.LOST))
        assertFalse(progress.complete(shot, scene))
    }
}
