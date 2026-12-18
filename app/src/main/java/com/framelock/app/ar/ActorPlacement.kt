package com.framelock.app.ar

import com.framelock.app.ar.gl.FloorAnchors
import com.framelock.app.ar.gl.FloorPoint

import com.framelock.core.continuity.ActionLine
import com.framelock.core.model.ActorSetup
import com.framelock.core.model.SceneSetup
import com.framelock.core.model.Subject
import com.framelock.core.model.NoAxis
import com.framelock.core.model.Vec2
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotTrackingException
import com.google.ar.core.exceptions.ResourceExhaustedException

internal data class ActorPositions(val a: Vec2? = null, val b: Vec2? = null)

internal class ActorPlacement(private val publish: (ActorSetup) -> Unit) {
    private var singlePublisher: ((SceneSetup) -> Unit)? = null

    @Synchronized
    fun configureSingleSubject(callback: ((SceneSetup) -> Unit)?) {
        reset()
        singlePublisher = callback
    }
    private val anchors = mutableListOf<Anchor>()
    private var tap: Pair<Float, Float>? = null
    private var published = false

    @Volatile
    var positions = ActorPositions()
        private set

    @Volatile
    var floorAnchors: FloorAnchors? = null
        private set

    @Synchronized
    fun tap(x: Float, y: Float) {
        if (!published) tap = x to y
    }

    @Synchronized
    fun reset() {
        anchors.forEach { it.detach() }
        anchors.clear()
        tap = null
        published = false
        positions = ActorPositions()
        floorAnchors = null
    }

    @Synchronized
    fun placeTestActors() {
        reset()
        if (singlePublisher != null) updatePositions(floatArrayOf(0f, 0f, 0f), null)
        else updatePositions(floatArrayOf(-1f, 0f, 0f), floatArrayOf(1f, 0f, 0f))
    }

    // Hit tests must use the current frame on the render thread.
    @Synchronized
    fun onFrame(frame: Frame): String? {
        val pending = tap
        tap = null
        val hint = if (pending != null) place(frame, pending.first, pending.second) else null
        // Never project simulated positions or stale poses from paused anchors into the preview.
        if (anchors.isEmpty() || frame.camera.trackingState != TrackingState.TRACKING ||
            anchors.any { it.trackingState != TrackingState.TRACKING }) {
            floorAnchors = null
        } else {
            val first = anchors.first().pose.translation
            val second = anchors.getOrNull(1)?.pose?.translation
            updatePositions(first, second)
            floorAnchors = FloorAnchors(FloorPoint(groundPlane(first), first[1]),
                second?.let { FloorPoint(groundPlane(it), it[1]) })
        }
        return hint
    }

    private fun place(frame: Frame, x: Float, y: Float): String? {
        val noPlane = "No floor plane yet. Move slowly and tap the floor again."
        if (frame.camera.trackingState != TrackingState.TRACKING ||
            anchors.any { it.trackingState != TrackingState.TRACKING }) return noPlane

        val hit = frame.hitTest(x, y).firstOrNull { result ->
            val plane = result.trackable as? Plane
            plane != null && plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
                plane.trackingState == TrackingState.TRACKING && plane.isPoseInPolygon(result.hitPose)
        } ?: return noPlane

        val first = anchors.firstOrNull()
        if (first != null) {
            val candidate = ActorSetup(
                actorA = groundPlane(first.pose.translation),
                actorB = groundPlane(hit.hitPose.translation)
            )
            if (!ActionLine.isValidAxis(candidate)) return "Place Actor B at least 30 cm from Actor A."
        }
        return try {
            anchors.add(hit.createAnchor())
            null
        } catch (_: NotTrackingException) {
            noPlane
        } catch (_: ResourceExhaustedException) {
            "Could not create anchor. Reset and try again."
        }
    }

    private fun updatePositions(first: FloatArray, second: FloatArray?) {
        val a = groundPlane(first)
        val b = second?.let(::groundPlane)
        positions = ActorPositions(a, b)
        // ARCore refines poses continuously. Re-publishing would clear shot locks.
        val single = singlePublisher
        if (!published && single != null) {
            single(SceneSetup(listOf(Subject("A", "Subject", a)), listOf(NoAxis)))
            published = true
        } else if (b != null && !published) {
            publish(ActorSetup(actorA = a, actorB = b))
            published = true
        }
    }
}
