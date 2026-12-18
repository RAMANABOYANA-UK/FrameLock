package com.framelock.app

import com.framelock.core.model.Vec2
import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Test

class MapProjectionTest {
    private val a = Vec2(-1.0, 0.0)
    private val b = Vec2(1.0, 0.0)

    @Test fun fitsCameraAndActorsWithUniformScaleAndMargin() {
        val camera = Vec2(0.0, -4.0)
        val map = MapProjection(a, b, camera, 200f, 120f, 10f)
        assertEquals(MapPoint(75f, 110f), map.project(a))
        assertEquals(MapPoint(125f, 110f), map.project(b))
        assertEquals(MapPoint(100f, 10f), map.project(camera))
    }

    @Test fun horizontalAxisWithoutCameraStaysCentered() {
        val map = MapProjection(a, b, null, 150f, 150f, 20f)
        assertEquals(MapPoint(20f, 75f), map.project(a))
        assertEquals(MapPoint(130f, 75f), map.project(b))
    }

    @Test fun replayCrossesFromBelowToAboveTheAxis() {
        for (z in listOf(1.5, -1.5)) {
            val camera = Vec2(0.0, z)
            val map = MapProjection(a, b, camera, 120f, 120f, 10f)
            assertEquals((z * 50).toFloat(), map.project(camera).y - map.project(a).y, 0.001f)
        }
    }

    @Test fun zeroPointsUpAndPositiveYawTurnsRight() {
        val directions = listOf(MapPoint(0f, -1f), MapPoint(1f, 0f), MapPoint(0f, 1f), MapPoint(-1f, 0f))
        directions.forEachIndexed { index, expected ->
            val actual = headingVector(index * PI / 2)
            assertEquals(expected.x, actual.x, 0.0001f)
            assertEquals(expected.y, actual.y, 0.0001f)
        }
    }
}
