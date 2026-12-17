package com.framelock.app.ar

import com.framelock.core.model.CameraPose
import com.google.ar.core.Frame

internal class ArCorePoseSource : PoseSource {
    private val mapper = CameraPoseMapper()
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
    fun onFrame(frame: Frame) {
        listener?.invoke(mapper.fromFrame(frame))
    }
}
