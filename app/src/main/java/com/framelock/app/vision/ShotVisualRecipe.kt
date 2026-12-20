package com.framelock.app.vision

import com.framelock.app.ar.gl.GuidePose
import com.framelock.core.model.*
import kotlin.math.PI

internal enum class InstructionalSubject { PERSON, PAIR, GROUP, PRODUCT, ENVIRONMENT }

internal data class ShotVisualRecipe(
    val subject:InstructionalSubject,
    val composition:Guide,
    val start:GuidePose,
    val roll:Double,
    val movementId:String,
    val lighting:LightIntent?,
    val rules:List<String>,
    val guidance:GuidanceLevel,
    val format:ShotFormat,
    val spatialInstruction:Boolean
)

/** Scale and pose are illustrative. Defaults describe a suggested scene, never detected geometry. */
internal fun visualRecipe(shot:ShotType):ShotVisualRecipe {
    val id=shot.id
    val plan=shot.defaults
    val guide=guideFor(id)
    val subject=when {
        id=="group" -> InstructionalSubject.GROUP
        guide.shape in setOf(Shape.PAIR,Shape.SHOULDER) -> InstructionalSubject.PAIR
        guide.shape==Shape.PRODUCT -> InstructionalSubject.PRODUCT
        guide.shape in setOf(Shape.LANDSCAPE,Shape.BUILDING) -> InstructionalSubject.ENVIRONMENT
        else -> InstructionalSubject.PERSON
    }
    val distance=plan.targetDistanceM?.takeIf { it>0 } ?: when(plan.shotSize) {
        ShotSize.EXTREME_WIDE -> 4.5
        ShotSize.WIDE -> 3.1
        ShotSize.MEDIUM_WIDE -> 2.6
        ShotSize.MEDIUM -> 2.1
        ShotSize.MEDIUM_CLOSE_UP -> 1.4
        ShotSize.CLOSE_UP -> .85
        ShotSize.OVER_THE_SHOULDER -> 1.8
    }
    val height=plan.targetHeightM?.takeIf { it>0 } ?: when(id) {
        "ground_level","worm_eye" -> .35
        "birds_eye" -> 2.8
        "macro","insert" -> .9
        else -> when(plan.angle) { ShotAngle.HIGH_ANGLE -> 2.2; ShotAngle.LOW_ANGLE -> .7; else -> 1.45 }
    }
    val pitch=plan.targetPitchRad ?: when(id) {
        "birds_eye" -> -PI/3
        "ground_level","worm_eye" -> PI/5
        else -> when(plan.angle) { ShotAngle.HIGH_ANGLE -> -.35; ShotAngle.LOW_ANGLE -> .35; else -> 0.0 }
    }
    val start=when(id) {
        "profile" -> GuidePose(distance,height,0.0,-PI/2,pitch)
        "three_quarter" -> GuidePose(distance*.707,height,distance*.707,-PI/4,pitch)
        "rear_view" -> GuidePose(0.0,height,-distance,PI,pitch)
        else -> GuidePose(0.0,height,distance,0.0,pitch)
    }
    val movement=when(plan.movement) {
        Movement.ZOOM -> "static" // optical effect remains an explanation
        else -> if(shot.guidanceLevel==GuidanceLevel.REFERENCE) "static" else id
    }
    return ShotVisualRecipe(subject,guide,start,if(plan.angle==ShotAngle.DUTCH) PI/9 else 0.0,
        movement,when(id) { "silhouette" -> LightIntent.SILHOUETTE; "macro","insert" -> LightIntent.PRODUCT; else -> null },
        shot.rules,shot.guidanceLevel,plan.format,shot.category!=ShotCategory.COMPOSITION && shot.guidanceLevel!=GuidanceLevel.REFERENCE)
}
