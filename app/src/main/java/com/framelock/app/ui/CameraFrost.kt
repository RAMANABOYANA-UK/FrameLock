package com.framelock.app.ui

import androidx.core.graphics.createBitmap
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Sample only the app's own GL surface, never the composited window. One small texture is
 * shared by all panels. Copy off the render and UI threads and never queue a second request.
 */
@Composable
internal fun cameraFrost(view: SurfaceView): ImageBitmap? {
    var image by remember(view) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(view) {
        val handler = Handler(Looper.getMainLooper())
        while (isActive) {
            val surface = view.holder.surface
            if (view.isShown && surface.isValid && view.width > 0 && view.height > 0) {
                val step = (minOf(view.width, view.height) / 22).coerceAtLeast(1)
                val width = view.width / step
                val height = view.height / step
                image = withContext(Dispatchers.Default) {
                    samplePreview(surface, width, height, handler)?.asImageBitmap()
                }
            } else {
                image = null
            }
            delay(180)
        }
    }
    return image
}

internal suspend fun samplePreview(surface: Surface, width: Int, height: Int, handler: Handler): Bitmap? =
    suspendCancellableCoroutine { continuation ->
        val pixels = createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(surface, pixels, { status ->
                continuation.resume(if (status == PixelCopy.SUCCESS) pixels else null)
            }, handler)
        } catch (_: IllegalArgumentException) {
            // A rotation or a camera switch can release the surface during a copy.
            continuation.resume(null)
        }
    }
