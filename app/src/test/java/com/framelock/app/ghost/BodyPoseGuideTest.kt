package com.framelock.app.ghost

import com.framelock.app.vision.*
import org.junit.Assert.*
import org.junit.Test

class BodyPoseGuideTest {
    private val identity=floatArrayOf(0f,0f,1f,0f,0f,1f)

    private fun skeleton(raised:Boolean=false,missing:Int?=null,aspect:Float=1f,scale:Float=1f,dx:Float=0f):BodyGeometry {
        val points=MutableList(33) { Mark(.5f,.13f) }
        val joints=mapOf(0 to Mark(.5f,.15f),7 to Mark(.46f,.15f),8 to Mark(.54f,.15f),
            11 to Mark(.4f,.28f),12 to Mark(.6f,.28f),13 to Mark(.38f,if(raised) .16f else .44f),
            14 to Mark(.62f,.44f),15 to Mark(.36f,if(raised) .04f else .60f),16 to Mark(.64f,.60f),
            23 to Mark(.44f,.53f),24 to Mark(.56f,.53f),25 to Mark(.43f,.69f),26 to Mark(.57f,.69f),
            27 to Mark(.43f,.86f),28 to Mark(.57f,.86f),29 to Mark(.43f,.88f),30 to Mark(.57f,.88f),
            31 to Mark(.42f,.90f),32 to Mark(.58f,.90f))
        joints.forEach { (i,p) -> points[i]=p }
        return bodyGeometry(points.mapIndexed { i,p -> VisibleLandmark(Mark(.5f+(p.x-.5f)*scale/aspect+dx,.5f+(p.y-.5f)*scale),
            if(i==missing) .1f else .99f,.99f) },0,identity)!!
    }

    @Test fun geometryKeepsAllLandmarksAndVisiblePoints() {
        val body=skeleton(missing=15)
        assertEquals(33,body.landmarks.size)
        assertEquals(33,body.visiblePoints.size)
        assertEquals(.1f,body.landmarks[15].visibility)
        assertNull(body.visiblePoints[15])
    }

    @Test fun matchingPoseAndScaleAspectTranslationRemainAligned() {
        val target=bodyTarget(skeleton(),1f)!!
        val result=evaluateBodyPose(target,skeleton(aspect=1.5f,scale=.8f,dx=.07f),1.5f)
        assertEquals(true,result.matches)
        assertEquals(0f,result.meanErrorDeg!!,.001f)
    }

    @Test fun raiseAndLowerInstructionsUseScreenSideAndWorstLimb() {
        val down=bodyTarget(skeleton(),1f)!!
        val raised=bodyTarget(skeleton(raised=true),1f)!!
        val raise=evaluateBodyPose(raised,skeleton(),1f)
        assertEquals(false,raise.matches)
        assertEquals("Raise your screen-left arm.",raise.instruction)
        assertTrue(raise.maxErrorDeg!!>90f)
        val lower=evaluateBodyPose(down,skeleton(raised=true),1f)
        assertEquals(false,lower.matches)
        assertEquals("Lower your screen-left arm.",lower.instruction)
    }

    @Test fun missingWristOrFullBodyNeverVerifies() {
        val target=bodyTarget(skeleton(),1f)!!
        assertNull(bodyTarget(skeleton(missing=15),1f))
        assertNull(evaluateBodyPose(target,skeleton(missing=15),1f).matches)
        assertNull(evaluateBodyPose(target,skeleton(missing=31),1f).matches)
        assertNull(evaluateBodyPose(null,skeleton(),1f).matches)
    }

    @Test fun neutralPresetUsesMeasuredLengthAndTargetSkeletonPlacement() {
        val body=skeleton(raised=true)
        val target=bodyTarget(body,1f,Mark(.5f,.15f),relaxed=true,label="Relaxed arms")!!
        val shoulder=target.points[11]!!; val elbow=target.points[13]!!
        assertTrue(elbow.y>shoulder.y)
        val source=bodyTarget(body,1f)!!
        fun length(t:BodyPoseTarget):Float {
            val a=t.points[11]!!; val b=t.points[13]!!
            return kotlin.math.hypot(a.x-b.x,a.y-b.y)
        }
        assertEquals(length(source),length(target),.0001f)
        val lines=poseSegments(target,GhostSlot("A",.5f,.2f,.1f),7f,400f,800f)
        assertEquals(poseLinks.size,lines.size)
        // The first link ends at the target head anchor.
        assertEquals(GhostPoint(200f,160f),lines.first().second)
    }

    @Test fun warpedTargetRetainsJointAnglesUnderTranslationAndAppliesRoll() {
        val target=bodyTarget(skeleton(),1f)!!
        val slot=GhostSlot("A",.5f,.2f,.1f)
        val translated=warpBodyTarget(target,slot,7f,1f,800f,floatArrayOf(1f,0f,12f,0f,1f,22f,0f,0f,1f))!!
        assertEquals(true,evaluateBodyPose(translated,skeleton(),1f).matches)
        val rotated=warpBodyTarget(target,slot,7f,1f,800f,floatArrayOf(0f,-1f,800f,1f,0f,0f,0f,0f,1f))!!
        assertEquals(false,evaluateBodyPose(rotated,skeleton(),1f).matches)
        assertTrue(evaluateBodyPose(rotated,skeleton(),1f).maxErrorDeg!!>85f)
    }

    @Test fun inferenceGateAndAssociationRejectStaleOrAmbiguousEvidence() {
        assertTrue(bodySampleDue(1000,0,0))
        assertFalse(bodySampleDue(1499,1000,0))
        assertTrue(bodySampleDue(1500,1000,1))
        assertFalse(bodySampleDue(3000,1000,2))
        assertTrue(bodyBelongsToFace(skeleton(),LiveFace(.5f,.15f,.1f,0f)))
        assertFalse(bodyBelongsToFace(skeleton(),LiveFace(.8f,.15f,.1f,0f)))
        assertFalse(bodyBelongsToFace(null,LiveFace(.5f,.15f,.1f,0f)))
    }
}
