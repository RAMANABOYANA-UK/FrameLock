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
import com.google.ar.core.InstantPlacementPoint
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotTrackingException
import com.google.ar.core.exceptions.ResourceExhaustedException

@kotlinx.serialization.Serializable
internal data class ActorPositions(val a: Vec2? = null, val b: Vec2? = null, val refining: Boolean = false)

private data class ActorMark(val anchor: Anchor, val instant: InstantPlacementPoint?) {
    val refining get() = instant != null &&
        instant.trackingMethod != InstantPlacementPoint.TrackingMethod.FULL_TRACKING
}

internal class ActorPlacement(private val publish: (ActorSetup) -> Unit) {
    var allowEstimates = true
    private var singlePublisher: ((SceneSetup) -> Unit)? = null

    @Synchronized
    fun configureSingleSubject(callback: ((SceneSetup) -> Unit)?) {
        reset()
        singlePublisher = callback
    }
    private val marks = mutableListOf<ActorMark>()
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
        if (!published && marks.size < (if (singlePublisher == null) 2 else 1)) tap = x to y
    }

    @Synchronized
    fun reset() {
        marks.forEach { it.anchor.detach() }
        marks.clear()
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
        var hint = if (pending != null) place(frame, pending.first, pending.second) else null
        if (!published && marks.any { it.anchor.trackingState == TrackingState.STOPPED }) {
            reset()
            return "Placement lost. Tap the floor again."
        }
        // Never project simulated positions or stale poses from paused anchors into the preview.
        if (marks.isEmpty() || frame.camera.trackingState != TrackingState.TRACKING ||
            marks.any { it.anchor.trackingState != TrackingState.TRACKING }) {
            floorAnchors = null
        } else {
            // ARCore moves attached anchors from estimated depth to the fitted plane.
            // Read the refined poses before publishing so locks never use provisional positions.
            val refining = marks.any { it.refining }
            val first = marks.first().anchor.pose.translation
            var second = marks.getOrNull(1)?.anchor?.pose?.translation
            if (!published && !refining && second != null && !ActionLine.isValidAxis(
                    ActorSetup(actorA = groundPlane(first), actorB = groundPlane(second)))) {
                marks.removeAt(1).anchor.detach()
                second = null
                hint = "Place Actor B at least 30 cm from Actor A."
            }
            updatePositions(first, second, refining)
            floorAnchors = FloorAnchors(FloorPoint(groundPlane(first), first[1]),
                second?.let { FloorPoint(groundPlane(it), it[1]) })
        }
        return hint
    }

    fun hasSurface(frame: Frame, x: Float, y: Float) =
        frame.camera.trackingState == TrackingState.TRACKING && floorHit(frame, x, y) != null

    private fun floorHit(frame: Frame, x: Float, y: Float) = frame.hitTest(x, y).firstOrNull { result ->
        val plane = result.trackable as? Plane
        plane != null && plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
            plane.trackingState == TrackingState.TRACKING && plane.isPoseInPolygon(result.hitPose)
    }

    private fun place(frame: Frame, x: Float, y: Float): String? {
        val noPlane = "No floor plane yet. Move slowly and tap the floor again."
        if (frame.camera.trackingState != TrackingState.TRACKING ||
            marks.any { it.anchor.trackingState != TrackingState.TRACKING }) return noPlane

        val hit = floorHit(frame, x, y) ?:
            (if (allowEstimates) frame.hitTestInstantPlacement(x, y, 2f).firstOrNull() else null) ?: return noPlane
        return try {
            marks.add(ActorMark(hit.createAnchor(), hit.trackable as? InstantPlacementPoint))
            null
        } catch (_: NotTrackingException) {
            noPlane
        } catch (_: ResourceExhaustedException) {
            "Could not create anchor. Reset and try again."
        }
    }

    private fun updatePositions(first: FloatArray, second: FloatArray?, refining: Boolean = false) {
        val a = groundPlane(first)
        val b = second?.let(::groundPlane)
        positions = ActorPositions(a, b, refining)
        if (refining) return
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
