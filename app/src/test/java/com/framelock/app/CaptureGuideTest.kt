package com.framelock.app

import com.framelock.app.vision.Shape
import com.framelock.app.vision.guideFor
import com.framelock.core.continuity.DemoSceneProvider
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureGuideTest {
    @Test fun demoShotsOpenTheirOwnFramingGuides() {
        val shots = DemoSceneProvider.cafeScene().shots
        assertEquals(listOf("master", "over_the_shoulder", "medium_close_up"), shots.map(::captureGuideId))
        assertEquals(listOf(Shape.PAIR, Shape.SHOULDER, Shape.FACE), shots.map { guideFor(captureGuideId(it)).shape })
    }

    @Test fun legacyShotsUsePlannedFraming() {
        val shots = DemoSceneProvider.cafeScene().shots.map { it.copy(shotTypeId = "") }
        assertEquals(listOf("master", "over_the_shoulder", "medium_close_up"), shots.map(::captureGuideId))
    }
}
