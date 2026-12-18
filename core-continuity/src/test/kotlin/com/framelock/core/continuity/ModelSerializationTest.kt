package com.framelock.core.continuity

import com.framelock.core.model.*
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelSerializationTest {
    private inline fun <reified T> roundTrip(value: T) {
        assertEquals(value, Json.decodeFromString<T>(Json.encodeToString(value)))
    }

    @Test fun legacyPoseAndExtendedPose() {
        val pose = Json.decodeFromString<CameraPose>(
            """{"timestampMs":12,"x":1.0,"z":-2.0,"yawRad":0.5}"""
        )
        assertEquals(CameraPose(12, 1.0, -2.0, 0.5), pose)
        assertEquals(0.0, pose.pitchRad, 0.0)
        assertEquals(0.0, pose.heightM, 0.0)
        roundTrip(pose.copy(pitchRad = -0.4, heightM = 1.75, trackingState = TrackingState.PAUSED))
    }

    @Test fun actorAdapterAndAllAxisTypes() {
        val actors = ActorSetup("Ana", Vec2(-1.0, 0.0), "Bo", Vec2(1.0, 0.0))
        val scene = actors.toSceneSetup()
        assertEquals(listOf(Subject("A", "Ana", actors.actorA), Subject("B", "Bo", actors.actorB)), scene.subjects)
        assertEquals(listOf(DialogueAxis("A", "B")), scene.axes)
        roundTrip(actors)
        roundTrip(scene.copy(
            subjects = scene.subjects + Subject("C", "Cam", Vec2(0.0, 3.0), 1.2, true),
            axes = scene.axes + listOf(MotionAxis("C", 1.57), GroupAxis("A", "C", listOf("B")), NoAxis)
        ))
    }

    @Test fun legacyShotAndExtendedPlans() {
        val shot = Json.decodeFromString<ShotPlan>(
            """{"shotNumber":1,"title":"Wide","shotSize":"WIDE","subject":"BOTH",
                "subjectName":"Both","expectedEyeline":"CENTER",
                "expectedScreenDirection":"CENTER","legalSide":"RIGHT"}"""
        )
        assertEquals("", shot.shotTypeId)
        assertEquals(Movement.STATIC, shot.movement)
        assertEquals(ShotFormat.LANDSCAPE_16_9, shot.format)
        assertNull(shot.targetDistanceM)
        assertNull(shot.targetPitchRad)
        assertNull(shot.targetHeightM)
        assertNull(shot.plannedPath)
        roundTrip(shot.copy(
            shotTypeId = "walk", movement = Movement.TRACKING, targetDistanceM = 2.5,
            targetPitchRad = 0.0, targetHeightM = 1.6, format = ShotFormat.PORTRAIT_9_16,
            plannedPath = listOf(Vec2(1.0, -2.0), Vec2(2.0, -3.0))
        ))
    }
}
