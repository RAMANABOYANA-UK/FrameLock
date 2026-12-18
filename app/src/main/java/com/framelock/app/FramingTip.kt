package com.framelock.app

import com.framelock.core.continuity.expectedFaceHeightRange
import com.framelock.core.model.FrameVisionObservation
import com.framelock.core.model.ShotSize

internal fun framingTip(size: ShotSize, face: FrameVisionObservation): String {
    val (low, high) = expectedFaceHeightRange(size)
    val height = face.faceHeightRatio
    return when {
        !face.faceDetected || height == null -> "Show one clear face"
        height < low -> "Face found · Frame tighter"
        height > high -> "Face found · Widen frame"
        (face.faceCenterX ?: 0.0) !in 0.15..0.85 || (face.faceCenterY ?: 0.0) !in 0.12..0.82 -> "Face near edge · Recenter"
        else -> "Face in frame"
    }
}
