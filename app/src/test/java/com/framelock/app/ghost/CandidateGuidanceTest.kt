package com.framelock.app.ghost

import com.framelock.app.ar.gl.*
import com.framelock.core.model.LegalSide
import org.junit.Assert.*
import org.junit.Test

class CandidateGuidanceTest {
    @Test fun mirroredDialoguePreservesRolesAndForeground() {
        for(id in listOf("master","two_shot","reverse","dirty_single","over_the_shoulder","group")) {
            val original=slotsFor(id)
            assertEquals(2,original.size)
            assertEquals(original,mirroredSlots(original,null))
            assertEquals(original,mirroredSlots(original,LegalSide.RIGHT))
            val flipped=mirroredSlots(original,LegalSide.LEFT)
            original.zip(flipped).forEach { (a,b) ->
                assertEquals(a.copy(cx=1-a.cx,yawDeg=-a.yawDeg),b)
            }
            assertEquals(id in listOf("dirty_single","over_the_shoulder"), flipped.first().rearView)
        }
        for(id in listOf("full","portrait","close_up","medium","reaction","clean_single")) {
            assertEquals(slotsFor(id).single(),mirroredSlots(slotsFor(id),LegalSide.LEFT).single())
        }
    }

    @Test fun edgeDisappearsWhenVisibleOrInvalid() {
        assertNull(edgeCue(.9f,1f,1f))
        assertNull(edgeCue(Float.NaN,2f,1f))
        assertEquals(EdgeCue.RIGHT,edgeCue(0f,0f,-1f))
        assertEquals(EdgeCue.LEFT,edgeCue(-2f,0f,1f))
        assertEquals(EdgeCue.DOWN,edgeCue(0f,-2f,1f))
        assertEquals(EdgeCue.UP,edgeCue(2f,3f,1f))
    }
}
