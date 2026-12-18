package com.framelock.app.ar

import com.framelock.core.continuity.ActionLine
import com.framelock.core.model.ActorSetup
import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import com.framelock.core.model.Vec2
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseCsvTest {
    private val header = "timestampMs,x,y,z,yawRad,tracking\n"

    @Test fun preservesTimeHeadingAndTrackingWhileDroppingHeight() {
        val poses = parsePoseCsv(("\uFEFF" + header +
            "100, 1.5, 99, -2, -0.75, TRACKING\n\n" +
            "350,1,2,3,0,PAUSED\n350,1,2,3,0,LOST").reader())
        assertEquals(CameraPose(100, 1.5, -2.0, -0.75, TrackingState.TRACKING), poses.first())
        assertEquals(listOf(TrackingState.PAUSED, TrackingState.LOST), poses.drop(1).map { it.trackingState })
    }

    @Test fun optionalColumnsAreIndependentAndReadByName() {
        fun read(extra: String, values: String) = parsePoseCsv(
            ("${header.trim()}$extra\n100,1,99,2,0.4,TRACKING$values").reader()
        ).single()
        val legacy = CameraPose(100, 1.0, 2.0, 0.4)
        assertEquals(legacy, read("", ""))
        assertEquals(legacy.copy(pitchRad = -0.3), read(",pitchRad", ",-0.3"))
        assertEquals(legacy.copy(heightM = 1.6), read(",heightM", ",1.6"))
        assertEquals(legacy.copy(heightM = 1.6, pitchRad = 0.2), read(",heightM,pitchRad", ",1.6,0.2"))
    }

    @Test fun rejectsInvalidInput() {
        val valid = "10,1,2,3,0,TRACKING"
        for (csv in listOf(
            "", header, "x,y,z\n$valid", header + "1,2,3", header + "$valid,extra",
            "${header.trim()},heightM\n$valid,NaN", "${header.trim()},pitchRad\n$valid,Infinity",
            "${header.trim()},heightM,heightM\n$valid,1,2",
            header + "-1,1,2,3,0,TRACKING", header + "$valid\n9,1,2,3,0,TRACKING",
            header + "0,1,NaN,3,0,TRACKING", header + "0,1,2,3,Infinity,TRACKING",
            header + "0,1,2,3,0,UNKNOWN", header + "0,,2,3,0,LOST"
        )) {
            val error = runCatching { parsePoseCsv(csv.reader()) }.exceptionOrNull()
            assertTrue("Expected invalid CSV: $csv", error is IllegalArgumentException)
        }
    }

    @Test fun sampleCrossesTableAxisExactlyOnce() {
        val setup = ActorSetup(actorA = Vec2(-1.0, 0.0), actorB = Vec2(1.0, 0.0))
        val poses = File("src/debug/assets/table_walk.csv").bufferedReader().use(::parsePoseCsv)
        val distances = poses.map { ActionLine.signedDistanceFromAxis(setup, it.position)!! }
        assertTrue(distances.first() > 0 && distances.last() < 0)
        assertEquals(1, distances.zipWithNext().count { (a, b) -> a * b < 0 })
    }
}
