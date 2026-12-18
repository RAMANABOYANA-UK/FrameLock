package com.framelock.core.continuity

import com.framelock.core.model.LegalSide
import com.framelock.core.model.PlanSource
import com.framelock.core.model.ScenePlan
import com.framelock.core.model.ScreenDirection
import com.framelock.core.model.ShotAngle
import com.framelock.core.model.ShotPlan
import com.framelock.core.model.ShotSize
import com.framelock.core.model.SubjectFocus

/**
 * Hardcoded offline-safe demo scene for the iQOO Builders Hackathon.
 * Matches the two-person café dialogue workflow:
 * 1. Wide Master (Riya & Kabir)
 * 2. Over-the-Shoulder on Riya
 * 3. Reverse on Kabir (planned on the same legal side so crossing the table triggers the red warning)
 */
object DemoSceneProvider {

    const val CAFE_SAMPLE_SCRIPT: String = """
INT. CORNER CAFE - DAY

RIYA (20s) and KABIR (20s) sit across from each other at a small wooden table.

RIYA
You told me you weren't going to leave without telling me.

KABIR
I tried calling twice. You didn't pick up.

RIYA
(quietly)
Then you should have knocked.
"""

    fun cafeScene(source: PlanSource = PlanSource.HARDCODED_DEMO): ScenePlan {
        // Placeholder default only; the real per-shot legal side comes from ShotLocker
        // based on where the camera stands when the user locks the master or individual shots.
        val placeholderSide = LegalSide.RIGHT
        return ScenePlan(
            sceneId = "demo-cafe-01",
            title = "Two-Person Café Scene",
            actorAName = "Riya",
            actorBName = "Kabir",
            source = source,
            shots = listOf(
                ShotPlan(
                    shotNumber = 1,
                    title = "Shot 1 · Wide Master",
                    shotTypeId = "master",
                    shotSize = ShotSize.WIDE,
                    angle = ShotAngle.EYE_LEVEL,
                    subject = SubjectFocus.BOTH,
                    subjectName = "Riya & Kabir",
                    expectedEyeline = ScreenDirection.CENTER,
                    expectedScreenDirection = ActionLine.expectedScreenDirection(placeholderSide, SubjectFocus.BOTH),
                    legalSide = placeholderSide,
                    notes = "Establish table geometry with Riya on screen-left and Kabir on screen-right."
                ),
                ShotPlan(
                    shotNumber = 2,
                    title = "Shot 2 · OTS on Riya",
                    shotTypeId = "over_the_shoulder",
                    shotSize = ShotSize.OVER_THE_SHOULDER,
                    angle = ShotAngle.EYE_LEVEL,
                    subject = SubjectFocus.ACTOR_A,
                    subjectName = "Riya",
                    expectedEyeline = ActionLine.expectedScreenDirection(placeholderSide, SubjectFocus.ACTOR_A),
                    expectedScreenDirection = ActionLine.expectedScreenDirection(placeholderSide, SubjectFocus.ACTOR_A),
                    legalSide = placeholderSide,
                    notes = "Riya looks left-to-right toward Kabir."
                ),
                ShotPlan(
                    shotNumber = 3,
                    title = "Shot 3 · Reverse on Kabir",
                    shotTypeId = "reverse",
                    shotSize = ShotSize.MEDIUM_CLOSE_UP,
                    angle = ShotAngle.EYE_LEVEL,
                    subject = SubjectFocus.ACTOR_B,
                    subjectName = "Kabir",
                    expectedEyeline = ActionLine.expectedScreenDirection(placeholderSide, SubjectFocus.ACTOR_B),
                    expectedScreenDirection = ActionLine.expectedScreenDirection(placeholderSide, SubjectFocus.ACTOR_B),
                    legalSide = placeholderSide,
                    notes = "Stay on the same side of the table so Kabir looks right-to-left back at Riya."
                )
            )
        )
    }
}
