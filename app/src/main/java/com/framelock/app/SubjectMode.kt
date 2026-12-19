package com.framelock.app

import com.framelock.app.ar.ActorPositions
import com.framelock.core.model.*
import java.util.Locale

internal enum class SubjectMode(val title: String) {
    DIALOGUE("Dialogue (2 people)"),
    SINGLE("Single subject");

    fun placement(positions: ActorPositions): String {
        fun label(name: String, point: Vec2?) = if (point == null) "$name · not placed"
            else String.format(Locale.US, "%s   x %.2f m   z %.2f m", name, point.x, point.z)
        val refinement = if (positions.refining) "\nApproximate · Move slowly to refine placement" else ""
        if (this == SINGLE) return if (positions.a == null) "Tap the floor once to place the subject"
            else label("Subject", positions.a) + refinement
        val hint = when {
            positions.a == null -> "\nTap the floor to place Actor A"
            positions.b == null -> "\nTap the floor to place Actor B"
            else -> ""
        }
        return label("Actor A", positions.a) + "\n" + label("Actor B", positions.b) + hint + refinement
    }

    fun ready(setup: SceneSetup?) = when (this) {
        SINGLE -> setup?.isSingleSubject == true
        DIALOGUE -> setup?.dialoguePair() != null
    }
}

internal val spatialPracticeIds = listOf("static", "handheld", "truck", "whip_pan", "pan", "dolly_in", "dolly_out", "arc", "tilt", "pedestal", "tracking", "push_in", "pull_out", "dolly",
    "medium", "medium_close_up", "close_up", "full", "environmental_portrait", "single", "insert", "macro", "eye_level")

internal fun singlePlan(library: Map<String, ShotType>): ScenePlan {
    // Example distance for the hold and orbit, matching the demo camera's starting radius.
    val shots = spatialPracticeIds.filter { it in library }.mapIndexed { i, id ->
        val entry = library.getValue(id)
        val radius = if (id == "static" || id == "arc") 1.5 else null
        entry.defaults.copy(shotNumber = i + 1, subject = SubjectFocus.ACTOR_A, subjectName = "Subject",
            expectedEyeline = ScreenDirection.CENTER, expectedScreenDirection = ScreenDirection.CENTER,
            targetDistanceM = radius)
    }
    return ScenePlan("single", "Single subject", "Subject", "", shots, PlanSource.HARDCODED_DEMO)
}
