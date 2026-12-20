package com.framelock.app.capture

import com.framelock.core.model.SceneSetup
import com.framelock.core.model.ShotPlan
import com.framelock.core.model.Vec2
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** A rehearsal reference, saved beside a clean capture. It is never evidence from the recording. */
@Serializable
internal data class CaptureSceneContext(
    val sceneId: String,
    val shot: ShotPlan,
    val setup: SceneSetup?,
    val lockedPosition: Vec2?,
    val lockedYawRad: Double?,
    val lockedPitchRad: Double?,
    val source: String
) {
    fun encode() = Json.encodeToString(serializer(), this)

    companion object {
        const val EXTRA = "captureSceneContext"
        fun decode(value: String?) = value?.let {
            runCatching { Json.decodeFromString(serializer(), it) }.getOrNull()
        }
        private fun sidecar(media: File) = File(media.parentFile, media.name + ".scene.json")
        @Synchronized fun save(media: File, context: CaptureSceneContext) = sidecar(media).writeAtomic(context.encode())
        fun read(media: File) = runCatching { decode(sidecar(media).readText()) }.getOrNull()
    }
}
