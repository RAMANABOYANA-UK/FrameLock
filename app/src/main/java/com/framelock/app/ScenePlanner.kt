package com.framelock.app

import com.framelock.core.continuity.ActionLine
import com.framelock.core.continuity.DemoSceneProvider
import com.framelock.core.continuity.ScriptParser
import com.framelock.core.model.*

/** Local planning recognizes two screenplay cues. It never sends text off the device. */
internal object ScenePlanner {
    private val cue = Regex("""^([\p{L}][\p{L} .'-]{0,31})(?:\s*\([^)]*\))?(:.*)?$""")
    private val heading = Regex("""^(?:INT|EXT|INT/EXT)\.?\s+""", RegexOption.IGNORE_CASE)

    fun fromScript(script: String): ScenePlan? {
        val lines = script.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val title = lines.firstOrNull { heading.containsMatchIn(it) }
            ?.replaceFirst(heading, "")?.take(60) ?: "Dialogue"
        val cast = lines.asSequence().filterNot { heading.containsMatchIn(it) }.mapNotNull { line ->
            val match = cue.matchEntire(line) ?: return@mapNotNull null
            val name = match.groupValues[1].trim()
            if (name.uppercase() in setOf("CUT TO", "FADE IN", "FADE OUT", "DISSOLVE TO") ||
                name.endsWith('.') || (match.groupValues[2].isEmpty() && name != name.uppercase())) null
            else name.lowercase().replaceFirstChar { it.uppercase() }
        }.distinct().take(3).toList()
        if (cast.size != 2) return null
        return create(title, cast[0], cast[1], defaultShots())
    }

    fun defaultShots() = DemoSceneProvider.cafeScene().shots.map { it.copy(title = when (it.subject) {
        SubjectFocus.BOTH -> "Wide Master"
        SubjectFocus.ACTOR_A -> "Over the shoulder"
        SubjectFocus.ACTOR_B -> "Reverse"
    }, notes = "") }

    fun create(title: String, actorA: String, actorB: String, shots: List<ShotPlan>): ScenePlan {
        val a = actorA.trim()
        val b = actorB.trim()
        require(title.isNotBlank() && a.isNotEmpty() && b.isNotEmpty() && !a.equals(b, true))
        require(shots.size in 1..ScriptParser.MAX_SHOTS)
        val planned = shots.mapIndexed { i, shot ->
            val subject = when (shot.subject) {
                SubjectFocus.BOTH -> "$a & $b"
                SubjectFocus.ACTOR_A -> a
                SubjectFocus.ACTOR_B -> b
            }
            val direction = ActionLine.expectedScreenDirection(shot.legalSide, shot.subject)
            shot.copy(shotNumber = i + 1, subjectName = subject,
                expectedEyeline = direction, expectedScreenDirection = direction)
        }
        return ScenePlan("local-dialogue", title.trim(), a, b, planned, PlanSource.LOCAL)
    }
}
