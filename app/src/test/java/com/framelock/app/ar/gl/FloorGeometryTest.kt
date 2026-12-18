package com.framelock.app.ar.gl

import com.framelock.core.model.LegalSide
import com.framelock.core.model.Vec2
import org.junit.Assert.*
import org.junit.Test

class FloorGeometryTest {
    private fun p(x: Double, z: Double, y: Float = -1f) = FloorPoint(Vec2(x, z), y)
    private val a = p(0.0, 0.0)
    private val b = p(2.0, 0.0, -1.02f)

    @Test fun stripIsSixCentimetresWideAtAnchorElevations() {
        val axis = floorAxis(a, b, Vec2(1.0, 0.0), null)!!
        assertEquals(FloorQuad(p(0.0, -0.03), p(2.0, -0.03, b.y),
            p(0.0, 0.03), p(2.0, 0.03, b.y)), axis.strip)
        assertNull(axis.noGo)
        assertEquals(FloorQuad(p(-0.2, -0.2), p(0.2, -0.2),
            p(-0.2, 0.2), p(0.2, 0.2)), square(a, 0.2))
    }

    @Test fun rightLockShadesNegativeZAndFadesSymmetrically() {
        fun axis(z: Double) = floorAxis(a, b, Vec2(1.0, z), LegalSide.RIGHT)!!
        assertEquals(FloorQuad(a, b, p(0.0, -3.0), p(2.0, -3.0, b.y)), axis(0.0).noGo)
        assertEquals(1f, axis(0.0).fade)
        assertEquals(0.5f, axis(-0.5).fade)
        assertEquals(0.5f, axis(0.5).fade)
        assertEquals(0f, axis(1.0).fade)
        assertEquals(0f, axis(-2.0).fade)
    }

    @Test fun rotatedLeftLockShadesNegativeX() {
        val end = p(0.0, 4.0)
        val axis = floorAxis(a, end, Vec2(0.25, 1.0), LegalSide.LEFT)!!
        assertEquals(FloorQuad(a, end, p(-3.0, 0.0), p(-3.0, 4.0)), axis.noGo)
        assertEquals(0.75f, axis.fade)
    }

    @Test fun unstableAxisIsHidden() {
        assertNull(floorAxis(a, a, a.position, LegalSide.RIGHT))
        assertNull(floorAxis(a, b, a.position, LegalSide.ON_LINE)!!.noGo)
    }
}
