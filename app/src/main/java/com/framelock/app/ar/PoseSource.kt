package com.framelock.app.ar

import com.framelock.core.model.CameraPose

internal interface PoseSource {
    fun start(emit: (CameraPose) -> Unit)
    fun stop()
}
