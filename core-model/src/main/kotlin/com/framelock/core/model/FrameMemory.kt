package com.framelock.core.model

import kotlinx.serialization.Serializable

@Serializable
data class SpatialCamera(
    val sessionId: String,
    val position: List<Double>,
    /** Unit quaternion, x y z w, mapping camera axes into world axes. */
    val quaternion: List<Double>,
    val tracking: TrackingState
)

@Serializable
data class FrameIntrinsics(val fx: Float, val fy: Float, val cx: Float, val cy: Float,
                           val width: Int, val height: Int)

@Serializable
data class FrameContext(
    val sceneId: String,
    val shotNumber: Int,
    val shotTypeId: String,
    val scene: SceneSetup? = null,
    val legalSide: LegalSide? = null,
    val takeNumber: Int? = null
)

/** Manually marked image region in normalized coordinates. No biometric identity. */
@Serializable
data class FrameSubject(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    fun valid() = left in 0.0..1.0 && top in 0.0..1.0 && right in 0.0..1.0 &&
        bottom in 0.0..1.0 && right-left >= 0.1 && bottom-top >= 0.1
}

@Serializable
data class FrameMemory(
    val id: String,
    val name: String,
    val timestampMs: Long,
    val width: Int,
    val height: Int,
    val imageTimestampNs: Long? = null,
    val spatial: SpatialCamera? = null,
    val intrinsics: FrameIntrinsics? = null,
    val cameraId: String? = null,
    val context: FrameContext? = null,
    val imageKind: String = "preview",
    val version: Int = 1,
    val subject: FrameSubject? = null
)
