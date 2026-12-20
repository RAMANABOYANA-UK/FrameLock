package com.framelock.app.ghost

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class ViewSelectionTest {
    @Test fun targetBracketsAndOutsideRange() {
        assertNull(chooseViews(emptyList(),20f))
        val choice=chooseViews(listOf(0f,30f,60f),45f)!!
        assertNotNull(choice.secondary)
        assertEquals(.5f,choice.weight,.001f)
        assertEquals(15f,choice.deltaDeg,.001f)
        assertEquals(2,chooseViews(listOf(0f,30f,60f),75f)!!.primary)
    }
    @Test fun prefersRealAndUsesMirrorForOppositeSide() {
        val mirrored=chooseViews(listOf(0f,30f,60f),-60f)!!
        assertTrue(mirrored.primaryMirrored)
        assertEquals(2,mirrored.primary)
        assertFalse(chooseViews(listOf(-25f,30f),-30f)!!.primaryMirrored)
        val points=listOf(GhostPoint(.1f,.2f),GhostPoint(.8f,.2f),GhostPoint(.5f,.3f),GhostPoint(.2f,.6f),GhostPoint(.7f,.6f))
        val out=mirrorLandmarks(points)
        assertEquals(.2f,out[0].x,.001f)
        assertEquals(.3f,out[3].x,.001f)
    }
    @Test fun budgetKeepsFirstAndEvictsRedundantAngles() {
        val items=listOf(ViewBudgetItem(0,0,0f,4),ViewBudgetItem(0,1,30f,4),ViewBudgetItem(0,2,31f,4),
            ViewBudgetItem(0,3,60f,4),ViewBudgetItem(1,0,0f,4))
        val retained=evictViews(items,16)
        assertEquals(4,retained.size)
        assertTrue(retained.contains(items[0]) && retained.contains(items[4]))
        assertTrue(retained.contains(items[3]))
        val recycled=items.filter { it !in retained }
        assertEquals(1,recycled.size)
        val released=discardedViews(listOf(1,1,2,3),listOf(1,3,4,4),setOf(1,3))
        assertEquals(listOf(2,4),released)
        assertEquals(1,evictViews((0..5).map { ViewBudgetItem(0,it,it*10f,1) },100).let { 6-it.size })
    }
    @Test fun scanRequiresTwoGoodFramesAndSupportsSkipAndTimeout() {
        val state=ScanState(0,0,setOf(0))
        assertEquals(0,state.observe(29f,false,10).count)
        val first=state.observe(28f,true,10)
        val second=first.observe(30f,true,20)
        assertEquals(2,second.count)
        assertTrue(second.capture(30).complete)
        assertFalse(state.complete)
        assertEquals(0,state.observe(30f,true,46_000).count)
        assertTrue(state.finished(46_000))
        assertTrue(state.finished(100,skip=true))
        assertFalse(state.finished(100))
        assertEquals(0,first.observe(-30f,false,30).count)
    }
    @Test fun yawConventionMatchesAllAngles() {
        for(deg in -80..80 step 10) {
            val a=Math.toRadians(deg.toDouble())
            val matrix=FloatArray(16).apply { this[0]=cos(a).toFloat(); this[2]=-sin(a).toFloat(); this[5]=1f; this[8]=sin(a).toFloat();this[10]=cos(a).toFloat();this[15]=1f }
            assertEquals(deg.toFloat(),headPose(matrix)!!.yaw,.001f)
        }
    }
}
