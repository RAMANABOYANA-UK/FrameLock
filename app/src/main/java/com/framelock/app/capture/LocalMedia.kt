package com.framelock.app.capture

import android.content.Context
import android.media.MediaMetadataRetriever
import java.io.File
import java.util.UUID

internal fun Context.captureFolder() = File(filesDir, "captures")

// Only finalized files are visible to the library. Failed writes never replace an earlier take.
internal class LocalMedia(context: Context, mode: Mode) {
    private val folder = context.captureFolder().apply { mkdirs() }
    private val suffix = if (mode == Mode.PHOTO) "jpg" else "mp4"
    private val name = "${System.currentTimeMillis()}-${UUID.randomUUID()}"
    val pending = File(folder, "$name.part")
    val available get() = android.os.StatFs(folder.absolutePath).availableBytes
    fun finish(): File {
        check(pending.length() > 0) { "No media was written" }
        if (suffix == "mp4") {
            val metadata = MediaMetadataRetriever()
            try {
                metadata.setDataSource(pending.path)
                check(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes" &&
                    (metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) > 0) {
                    "No playable video was finalized"
                }
            } finally {
                metadata.release()
            }
        }
        val saved = File(folder, "$name.$suffix")
        check(pending.renameTo(saved)) { "Could not finalize local file" }
        return saved
    }
}
