package com.framelock.app.ar

import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import com.framelock.core.continuity.MeasuredDistance
import com.google.ar.core.Frame

internal class ArCorePoseSource : PoseSource {
    private val mapper = CameraPoseMapper()
    private val reader = CentreDepthReader()
    // Read synchronously by the pose callback before it posts to the UI thread.
    var depth: MeasuredDistance? = null
        private set
    private var listener: ((CameraPose) -> Unit)? = null

    @Synchronized
    override fun start(emit: (CameraPose) -> Unit) {
        listener = emit
    }

    // Wait for any in-flight GL callback before switching to replay.
    @Synchronized
    override fun stop() {
        listener = null
    }

    @Synchronized
    fun onFrame(frame: Frame, depthEnabled: Boolean = false) {
        val emit = listener ?: return
        val pose = mapper.fromFrame(frame)
        depth = if (depthEnabled && pose.trackingState == TrackingState.TRACKING && frame.timestamp != 0L)
            reader.read(frame) else null
        emit(pose)
    }
}
