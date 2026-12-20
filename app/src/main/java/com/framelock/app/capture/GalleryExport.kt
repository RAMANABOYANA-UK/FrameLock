package com.framelock.app.capture

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever as Retriever
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns as Column
import java.io.File

internal fun inspectCapture(file: File): ClipRecord {
    val record = ClipRecords.read(file)
    if (record.width != null && record.height != null) return record
    return runCatching {
        if (file.extension == "jpg") {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            check(bounds.outWidth > 0 && bounds.outHeight > 0)
            ClipRecords.update(file) { it.copy(width = bounds.outWidth, height = bounds.outHeight) }
        } else {
            val reader = Retriever()
            try {
                reader.setDataSource(file.path)
                ClipRecords.update(file) {
                    it.copy(width = reader.extractMetadata(Retriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull(),
                        height = reader.extractMetadata(Retriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull(),
                        durationMs = reader.extractMetadata(Retriever.METADATA_KEY_DURATION)?.toLongOrNull(),
                        hasAudio = reader.extractMetadata(Retriever.METADATA_KEY_HAS_AUDIO)?.let { flag -> flag == "yes" })
                }
            } finally { reader.release() }
        }
    }.getOrDefault(record)
}

internal object GalleryExport {
    @Suppress("DEPRECATION")
    @Synchronized fun save(resolver: ContentResolver, file: File, owner: String): ClipRecord = synchronized(ClipRecords) {
        if (Build.VERSION.SDK_INT < 29) error("Use Share on this Android version")
        check(file.isFile && file.length() > 0)
        val video = file.extension == "mp4"
        val collection = if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val path = if (video) "Movies/FrameLock/" else "Pictures/FrameLock/"
        val name = "FrameLock-" + file.name
        // Reconcile a crash after publishing but before the private receipt was synced.
        var pending: android.net.Uri? = null
        val existing = checkNotNull(resolver.query(MediaStore.setIncludePending(collection),
            arrayOf(Column._ID, Column.IS_PENDING, Column.SIZE),
            "${Column.DISPLAY_NAME}=? AND ${Column.RELATIVE_PATH}=? AND ${Column.OWNER_PACKAGE_NAME}=?", arrayOf(name,path,owner), null)).use {
            if (it.moveToFirst()) {
                val found = ContentUris.withAppendedId(collection, it.getLong(0))
                if (it.getInt(1) == 1) {
                    pending = found
                    null
                } else {
                    check(it.getLong(2) == file.length())
                    found
                }
            } else null
        }
        val uri = existing ?: run {
            val row = pending ?: checkNotNull(resolver.insert(collection, ContentValues().apply {
                put(Column.DISPLAY_NAME, name)
                put(Column.RELATIVE_PATH, path)
                put(Column.MIME_TYPE, if (video) "video/mp4" else "image/jpeg")
                put(Column.IS_PENDING, 1)
            }))
            try {
                checkNotNull(resolver.openOutputStream(row,"wt")).use { output ->
                    file.inputStream().use { check(it.copyTo(output) == file.length()) }
                }
                check(resolver.update(row, ContentValues().apply { put(Column.IS_PENDING,0) }, null,null) == 1)
                row
            } catch (failure: Exception) {
                runCatching { resolver.delete(row,null,null) }
                throw failure
            }
        }
        ClipRecords.update(file) { it.copy(gallery = uri.toString()) }
    }
}
