package com.framelock.app.ar.gl

import android.opengl.GLES20.*
import android.opengl.Matrix
import com.framelock.core.model.LegalSide
import com.framelock.core.model.Vec2
import com.google.ar.core.Camera
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class FloorRenderer {
    private val view = FloatArray(16)
    private val projection = FloatArray(16)
    private val vp = FloatArray(16)
    private val vertices = ByteBuffer.allocateDirect(4 * 5 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private var program = 0
    private var matrix = 0
    private var tint = 0
    private var style = 0

    fun create(shader: (Int, String) -> Int) {
        program = glCreateProgram()
        for ((type, source) in listOf(GL_VERTEX_SHADER to FLOOR_VERTEX, GL_FRAGMENT_SHADER to FLOOR_FRAGMENT)) {
            val id = shader(type, source)
            glAttachShader(program, id)
            glDeleteShader(id)
        }
        glBindAttribLocation(program, 0, "world")
        glBindAttribLocation(program, 1, "local")
        glLinkProgram(program)
        val status = IntArray(1)
        glGetProgramiv(program, GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { glGetProgramInfoLog(program) }
        matrix = glGetUniformLocation(program, "viewProjection")
        tint = glGetUniformLocation(program, "tint")
        style = glGetUniformLocation(program, "style")
    }

    fun draw(camera: Camera, anchors: FloorAnchors, target: Vec2?, legal: LegalSide?) {
        val (a, b) = anchors
        val pose = camera.pose
        val axis = b?.let { floorAxis(a, it, Vec2(pose.tx().toDouble(), pose.tz().toDouble()), legal) }
        camera.getViewMatrix(view, 0)
        camera.getProjectionMatrix(projection, 0, 0.1f, 30f)
        Matrix.multiplyMM(vp, 0, projection, 0, view, 0)
        glUseProgram(program)
        glUniformMatrix4fv(matrix, 1, false, vp, 0)
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        glEnableVertexAttribArray(0)
        glEnableVertexAttribArray(1)
        try {
            if (axis != null) {
                if (axis.noGo != null && axis.fade > 0f) {
                    quad(axis.noGo, 0, 1f, 0.06f, 0.09f, 0.38f * axis.fade)
                }
                quad(axis.glow, 1, 0f, 0.85f, 1f, 0.65f)
                quad(axis.strip, 0, 0.65f, 1f, 1f, 0.76f)
            }
            quad(square(a, 0.22), 2, 0.1f, 0.9f, 1f, 0.95f)
            if (b != null) quad(square(b, 0.22), 2, 1f, 0.73f, 0.18f, 0.95f)
            if (target != null) {
                val floor = if (b == null) a.y else (a.y + b.y) / 2f
                quad(square(FloorPoint(target, floor), 0.32), 3, 0.35f, 1f, 0.54f, 0.95f)
            }
        } finally {
            glDisable(GL_BLEND)
            glDisableVertexAttribArray(0)
            glDisableVertexAttribArray(1)
        }
    }

    private fun vertex(point: FloorPoint, u: Float, v: Float) {
        vertices.put(point.position.x.toFloat()).put(point.y).put(point.position.z.toFloat()).put(u).put(v)
    }

    private fun quad(q: FloorQuad, kind: Int, r: Float, g: Float, b: Float, alpha: Float) {
        vertices.clear()
        vertex(q.a0, -1f, -1f)
        vertex(q.b0, 1f, -1f)
        vertex(q.a1, -1f, 1f)
        vertex(q.b1, 1f, 1f)
        vertices.position(0)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 20, vertices)
        vertices.position(3)
        glVertexAttribPointer(1, 2, GL_FLOAT, false, 20, vertices)
        glUniform4f(tint, r, g, b, alpha)
        glUniform1i(style, kind)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }
}
