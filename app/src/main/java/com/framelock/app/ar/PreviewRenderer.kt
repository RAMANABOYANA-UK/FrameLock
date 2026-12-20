package com.framelock.app.ar

import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import com.framelock.app.ar.gl.FloorRenderer
import com.framelock.app.ar.gl.FloorScene
import com.google.ar.core.TrackingState
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

internal class PreviewRenderer(
    private val session: ArSession,
    private val rotation: () -> Int,
    private val onFrame: (Frame) -> Unit,
    private val onError: (Exception) -> Unit,
    private val floorScene: () -> FloorScene? = { null },
    private val ghostDraw: ((Frame,com.framelock.app.ghost.GhostBillboardRenderer)->Unit)? = null
) : GLSurfaceView.Renderer {
    private val floor = FloorRenderer()
    private val ghostRenderer=com.framelock.app.ghost.GhostBillboardRenderer()
    private fun buffer() = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val quad = buffer().apply {
        put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        rewind()
    }
    private val uv = buffer()
    private val depthUv = buffer()
    private var texture = 0
    private var program = 0
    private var width = 0
    private var height = 0
    private var failed = false

    private fun shader(type: Int, source: String): Int {
        val id = glCreateShader(type)
        glShaderSource(id, source)
        glCompileShader(id)
        val status = IntArray(1)
        glGetShaderiv(id, GL_COMPILE_STATUS, status, 0)
        check(status[0] != 0) { glGetShaderInfoLog(id) }
        return id
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        failed = false
        try {
            val names = IntArray(1)
            glGenTextures(1, names, 0)
            texture = names[0]
            glBindTexture(GL_TEXTURE_EXTERNAL_OES, texture)
            glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            program = glCreateProgram()
            glAttachShader(program, shader(GL_VERTEX_SHADER, """
                attribute vec2 position;
                attribute vec2 texCoord;
                varying vec2 uv;
                void main() {
                    gl_Position = vec4(position, 0.0, 1.0);
                    uv = texCoord;
                }
            """))
            glAttachShader(program, shader(GL_FRAGMENT_SHADER, """
                #extension GL_OES_EGL_image_external : require
                precision mediump float;
                uniform samplerExternalOES camera;
                varying vec2 uv;
                void main() { gl_FragColor = texture2D(camera, uv); }
            """))
            glBindAttribLocation(program, 0, "position")
            glBindAttribLocation(program, 1, "texCoord")
            glLinkProgram(program)
            glGetProgramiv(program, GL_LINK_STATUS, names, 0)
            check(names[0] != 0) { glGetProgramInfoLog(program) }
            floor.create(::shader)
            if(ghostDraw!=null) ghostRenderer.create(::shader)
        } catch (e: Exception) {
            failed = true
            onError(e)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = width
        this.height = height
        glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (failed || width == 0 || height == 0) return
        try {
            val started = System.nanoTime()
            val frame = session.update(texture, rotation(), width, height)
            onFrame(frame)
            if (frame.timestamp == 0L) return
            frame.transformCoordinates2d(
                Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quad,
                Coordinates2d.TEXTURE_NORMALIZED, uv
            )
            glUseProgram(program)
            glActiveTexture(GL_TEXTURE0)
            glBindTexture(GL_TEXTURE_EXTERNAL_OES, texture)
            glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, quad)
            glVertexAttribPointer(1, 2, GL_FLOAT, false, 0, uv)
            glEnableVertexAttribArray(0)
            glEnableVertexAttribArray(1)
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
            val camera = frame.camera
            if (camera.trackingState == TrackingState.TRACKING) {
                floorScene()?.let {
                    if (session.depthEnabled) frame.transformCoordinates2d(
                        Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quad,
                        Coordinates2d.IMAGE_NORMALIZED, depthUv
                    )
                    floor.draw(frame,width,height,depthUv,session.depthEnabled,it.anchors, it.target, it.legal, it.route,it.lightMarks,it.placements)
                }
                ghostDraw?.invoke(frame,ghostRenderer)
            } else if(ghostDraw!=null) {
                ghostRenderer.clear()
            }
            com.framelock.app.capture.RuntimeStats.render(System.nanoTime()-started, camera.trackingState == TrackingState.TRACKING)
        } catch (e: Exception) {
            failed = true
            onError(e)
        }
    }
}
