package com.framelock.app.ar.gl

import android.opengl.GLES20.*
import com.google.ar.core.Frame
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Sparse raw depth in camera texture coordinates. Zero cells leave virtual geometry visible. */
internal class DepthMask {
    private val width = 80
    private val height = 60
    private val data = ByteBuffer.allocateDirect(width*height)
    private var texture = 0
    private var last = 0L
    private var validUntil = 0L

    fun create() {
        val ids = IntArray(1)
        glGenTextures(1,ids,0)
        texture = ids[0]
        bind()
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
        data.clear()
        glTexImage2D(GL_TEXTURE_2D,0,GL_LUMINANCE,width,height,0,GL_LUMINANCE,GL_UNSIGNED_BYTE,data)
        validUntil = 0
        last = 0
    }

    private fun bind() {
        glActiveTexture(GL_TEXTURE1)
        glBindTexture(GL_TEXTURE_2D,texture)
        glActiveTexture(GL_TEXTURE0)
    }

    fun update(frame: Frame, enabled: Boolean): Boolean {
        bind()
        if (!enabled) return false
        if (frame.timestamp-last in 0..100_000_000L) return frame.timestamp<=validUntil
        last = frame.timestamp
        validUntil = 0
        try {
            frame.acquireRawDepthImage16Bits().use { depth ->
                frame.acquireRawDepthConfidenceImage().use { confidence ->
                    if (depth.timestamp != confidence.timestamp || frame.timestamp-depth.timestamp !in 0..150_000_000L ||
                        depth.width!=confidence.width || depth.height!=confidence.height) return false
                    val d = depth.planes.first()
                    val c = confidence.planes.first()
                    val bytes = d.buffer.order(ByteOrder.LITTLE_ENDIAN)
                    val reliability = c.buffer
                    data.clear()
                    for (row in 0 until height) for (col in 0 until width) {
                        val x = (2*col+1)*depth.width/(2*width)
                        val y = (2*row+1)*depth.height/(2*height)
                        val conf = reliability.get(y*c.rowStride+x*c.pixelStride).toInt() and 255
                        val mm = bytes.getShort(y*d.rowStride+x*d.pixelStride).toInt() and 65535
                        data.put(if (conf>=180 && mm in 200..10000) (mm/40).toByte() else 0)
                    }
                    data.flip()
                    glTexSubImage2D(GL_TEXTURE_2D,0,0,0,width,height,GL_LUMINANCE,GL_UNSIGNED_BYTE,data)
                    validUntil = depth.timestamp+150_000_000L
                }
            }
        } catch (_: Exception) { return false }
        return true
    }
}
