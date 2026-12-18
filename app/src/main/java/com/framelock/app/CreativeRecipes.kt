package com.framelock.app

import android.content.Context
import com.framelock.core.model.*

internal enum class Experience { BEGINNER, CREATOR, PRO }
internal fun Context.experience(): Experience = runCatching {
    Experience.valueOf(getSharedPreferences("creative", 0).getString("level", "BEGINNER")!!)
}.getOrDefault(Experience.BEGINNER)

internal data class ShotRecipe(val id: String, val purpose: String, val prepare: String, val movement: String, val difficulty: String = "Easy")
internal val recipes = listOf(
    ShotRecipe("static", "Give the viewer time to notice details.", "Choose a subject and hold your phone comfortably.", "Hold the camera steady."),
    ShotRecipe("pan", "Reveal a scene from side to side.", "Choose a starting point and an ending point.", "Turn slowly in place. Keep your feet still."),
    ShotRecipe("tilt", "Reveal height or vertical detail.", "Choose a tall subject.", "Tilt your phone slowly up or down."),
    ShotRecipe("dolly_in", "Build intimacy or tension.", "Leave room between you and your subject.", "Walk slowly toward the subject."),
    ShotRecipe("dolly_out", "Reveal the surroundings.", "Check the space behind you before moving.", "Move slowly away from the subject."),
    ShotRecipe("arc", "Show depth around a subject.", "Choose a stationary subject with space around it.", "Walk in a curve while pointing at the subject.", "Practice"),
    ShotRecipe("close_up", "Emphasize an expression or detail.", "Choose the detail you want to highlight.", "Fill the frame with the detail."),
    ShotRecipe("over_the_shoulder", "Show a conversation from one person's perspective.", "Place one person in front and another facing you.", "Frame the second person beside the first person's shoulder.", "Practice")
).associateBy { it.id }

internal fun recipe(shot: ShotType) = recipes[shot.id] ?: ShotRecipe(shot.id, shot.description, shot.howToShoot.first(), shot.howToShoot.last())
internal fun guidance(results: List<RuleResult>, fallback: String): String {
    val failure = results.firstOrNull { it.verdict == RuleVerdict.FAIL && it.ruleId == "line" }
        ?: results.firstOrNull { it.verdict == RuleVerdict.FAIL && it.ruleId == "shake" }
    return when (failure?.ruleId) {
        "line" -> "Return to the original side of the conversation."
        "shake" -> "Hold your phone steadier."
        else -> fallback
    }
}

internal enum class CoachStage { UNDERSTAND, PREPARE, POSITION, READY, GUIDE, FINISH, REVIEW }
internal class CoachFlow {
    var stage = CoachStage.UNDERSTAND
        private set
    fun advance(): CoachStage {
        stage = when(stage) {
            CoachStage.UNDERSTAND -> CoachStage.PREPARE
            CoachStage.PREPARE -> CoachStage.POSITION
            CoachStage.POSITION -> CoachStage.READY
            CoachStage.READY -> CoachStage.GUIDE
            CoachStage.GUIDE -> CoachStage.FINISH
            CoachStage.FINISH -> CoachStage.REVIEW
            CoachStage.REVIEW -> CoachStage.REVIEW
        }
        return stage
    }
    fun retake() { stage = CoachStage.PREPARE }
}

/** Completion is a sensor practice result, based on the existing path rule. */
internal class PracticeProgress {
    private val poses = ArrayList<CameraPose>()
    private var interrupted = false
    fun reset() { poses.clear(); interrupted = false }
    fun sample(pose: CameraPose) {
        if (pose.trackingState != TrackingState.TRACKING) { interrupted = true; return }
        val previous = poses.lastOrNull()
        if (previous != null && pose.timestampMs <= previous.timestampMs) return
        if (previous != null && pose.timestampMs - previous.timestampMs > 500) interrupted = true
        if (poses.size >= 3600) { interrupted = true; return }
        poses.add(pose)
    }
    fun complete(shot: ShotPlan, setup: SceneSetup?): Boolean {
        if (interrupted || poses.size < 10 || setup == null) return false
        if (!com.framelock.core.continuity.PathRule.applies(shot)) return false
        return com.framelock.core.continuity.PathRule.evaluate(
            com.framelock.core.continuity.RuleContext(setup, shot, poses.toList())
        ).verdict == RuleVerdict.PASS
    }
}
