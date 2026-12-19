package com.framelock.app.ar

import android.media.Image
import com.framelock.core.continuity.MeasuredDistance
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.exceptions.NotTrackingException
import com.google.ar.core.exceptions.NotYetAvailableException
import com.google.ar.core.exceptions.ResourceExhaustedException
import java.nio.ByteOrder

/** GL thread only. Never poll, retain an image or copy an entire depth map. */
internal class CentreDepthReader {
    private val centre = floatArrayOf(0.5f, 0.5f)
    private val uv = FloatArray(2)

    fun read(frame: Frame, x:Float=.5f,y:Float=.5f): MeasuredDistance? {
        centre[0]=x
        centre[1]=y
        frame.transformCoordinates2d(Coordinates2d.VIEW_NORMALIZED, centre, Coordinates2d.IMAGE_NORMALIZED, uv)
        if (uv.any { it !in 0f..1f }) return null
        val mm = available { frame.acquireDepthImage16Bits().use { if (frame.timestamp-it.timestamp in 0..150_000_000L) pixel(it, true) else 0 } } ?: return null
        if (mm == 0) return null
        // ARCore exposes confidence only for raw depth. Use the same ray as a conservative
        // proxy for processed depth, including zero confidence in interpolated regions.
        val confidence = available { frame.acquireRawDepthConfidenceImage().use { if (frame.timestamp-it.timestamp in 0..150_000_000L) pixel(it, false) else 0 } }
        return MeasuredDistance(mm / 1000.0, confidence?.div(255.0))
    }

    private inline fun available(read: () -> Int): Int? = try {
        read()
    } catch (_: NotYetAvailableException) {
        null
    } catch (_: NotTrackingException) {
        null
    } catch (_: ResourceExhaustedException) {
        null
    }

    private fun pixel(image: Image, depth: Boolean): Int {
        val plane = image.planes[0]
        val x = (uv[0] * image.width).toInt().coerceAtMost(image.width - 1)
        val y = (uv[1] * image.height).toInt().coerceAtMost(image.height - 1)
        val data = plane.buffer.order(ByteOrder.LITTLE_ENDIAN)
        val offset = data.position() + y * plane.rowStride + x * plane.pixelStride
        return if (depth) data.getShort(offset).toInt() and 0xffff else data.get(offset).toInt() and 0xff
    }
}
