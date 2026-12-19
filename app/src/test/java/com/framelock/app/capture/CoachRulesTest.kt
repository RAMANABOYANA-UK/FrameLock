package com.framelock.app.capture

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class CoachRulesTest {
    private fun person(x:Float)=mapOf(0 to Joint(x,.2f),11 to Joint(x-.12f,.35f),12 to Joint(x+.12f,.35f))
    private val one=listOf(person(.5f))
    @Test fun readyPortrait() = assertTrue(evaluate(Look.WORK,one,.5f,false,true).ready)
    @Test fun missingGyroBlocksAuto() = assertFalse(evaluate(Look.WORK,one,.5f,false,null).ready)
    @Test fun noFalseProductCapture() = assertFalse(evaluate(Look.PRODUCT,emptyList(),.5f,false,true).ready)
    @Test fun coupleNeedsTwo() {
        assertFalse(evaluate(Look.PAIR,one,.5f,false,true).ready)
        assertTrue(evaluate(Look.PAIR,listOf(person(.68f),person(.32f)),.5f,false,true).ready)
    }
    @Test fun missingFeet() = assertFalse(evaluate(Look.ACTION,one,.5f,false,true).ready)
    @Test fun sceneProblemsBlockAuto() {
        assertFalse(evaluate(Look.WORK,one,.12f,false,true).ready)
        assertFalse(evaluate(Look.WORK,one,.5f,true,true).ready)
        assertFalse(evaluate(Look.WORK,one,.5f,false,false).ready)
    }
    @Test fun solarWindows() {
        val times=goldenHours(LocalDate.of(2026,3,20),ZoneOffset.UTC,0.0,0.0)
        assertTrue(times,times.contains("06:") && times.contains("18:"))
        assertEquals("No golden hour today",goldenHours(LocalDate.of(2026,6,21),ZoneOffset.UTC,89.0,0.0))
    }
}
