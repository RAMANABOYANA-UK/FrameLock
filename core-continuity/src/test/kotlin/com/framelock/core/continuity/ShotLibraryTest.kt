package com.framelock.core.continuity

import com.framelock.core.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class ShotLibraryTest {
    @Test fun loadsCompletePlansFromClasspath() {
        val shots = ShotLibrary.load()
        assertTrue(shots.size >= 60)
        assertEquals(ShotCategory.values().toSet(), shots.map { it.category }.toSet())
        assertEquals(shots.size, shots.map { it.id }.distinct().size)
        for (shot in shots) {
            assertEquals(shot.id, shot.defaults.shotTypeId)
            assertEquals(shot, ShotLibrary[shot.id])
            assertTrue(shot.howToShoot.size in 3..5)
        }
        for (id in listOf("dolly_zoom", "drone_orbit", "time_lapse", "slow_motion", "long_exposure")) {
            assertEquals(GuidanceLevel.REFERENCE, ShotLibrary[id]?.guidanceLevel)
        }
        assertEquals(ShotFormat.PORTRAIT_9_16, ShotLibrary["vertical_safe_zones"]?.defaults?.format)
    }

    @Test fun liveEntriesUseRegisteredMeasurementsOnly() {
        val live = ShotLibrary.load().filter { it.guidanceLevel == GuidanceLevel.LIVE }
        assertTrue(live.isNotEmpty())
        for (shot in live) {
            assertTrue(shot.rules.isNotEmpty())
            for (rule in shot.rules) {
                assertTrue("${shot.id} lists unknown rule $rule", rule in LiveRuleRegistry.ids)
                assertEquals(SensorReading.UNVERIFIED, LiveRuleRegistry.measure(rule, SensorInput(null)))
            }
        }
    }

    @Test fun readingsRequireEvidenceAndFollowWorldConventions() {
        val start = CameraPose(0, 0.0, 1.0, 0.0)
        val end = CameraPose(100, 1.0, 0.0, PI / 2, pitchRad = 0.3, heightM = 1.0)
        val input = SensorInput(end, start, pivot = Vec2(0.0, 0.0))
        fun read(id: String, sample: SensorInput = input) = LiveRuleRegistry.measure(id, sample)
        assertEquals(SensorReading.Metres(1.0), read("dolly"))
        assertEquals(SensorReading.Radians(PI / 2), read("pan"))
        assertEquals(SensorReading.Radians(-PI / 2), read("arc"))
        for (id in listOf("pitch", "tilt", "pedestal", "line", "unknown")) {
            assertEquals(SensorReading.UNVERIFIED, read(id))
        }
        val measured = input.copy(hasPitch = true, hasHeight = true)
        assertEquals(SensorReading.Radians(0.3), read("tilt", measured))
        assertEquals(SensorReading.Metres(1.0), read("pedestal", measured))
        for (id in LiveRuleRegistry.ids) {
            assertEquals(SensorReading.UNVERIFIED, read(id, measured.copy(current = end.copy(trackingState = TrackingState.PAUSED))))
        }
    }
}
