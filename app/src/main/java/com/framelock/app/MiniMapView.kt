package com.framelock.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import com.framelock.app.ar.ActorPositions
import com.framelock.core.model.CameraPose
import com.framelock.core.model.LegalSide
import kotlin.math.atan2
import kotlin.math.hypot

internal class MiniMapView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        strokeCap = Paint.Cap.ROUND
    }
    private var actors = ActorPositions()
    private var camera: CameraPose? = null
    private var legalSide: LegalSide? = null
    private var warning = LineWarning.GREY
    private var single = false

    fun update(positions: ActorPositions, pose: CameraPose?, side: LegalSide?, color: LineWarning,
               singleSubject: Boolean = false) {
        single = singleSubject
        actors = positions
        camera = pose
        legalSide = side
        warning = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val unit = minOf(width, height) / 150f
        canvas.drawColor(0xED14202B.toInt())
        val a = actors.a
        val b = actors.b
        if (a == null || (!single && b == null)) {
            paint.color = Color.LTGRAY
            paint.textSize = 13 * unit
            canvas.drawText(if (single) "Place subject" else "Place both actors", width / 2f, height / 2f + 4 * unit, paint)
            return
        }

        val pose = camera
        val map = MapProjection(a, b ?: a, pose?.position, width.toFloat(), height.toFloat(), 23 * unit)
        val first = map.project(a)
        if (!single && b != null) {
            val second = map.project(b)
            drawAxis(canvas, first, second, unit)
            drawActor(canvas, second, "B", unit)
        }
        drawActor(canvas, first, if (single) "S" else "A", unit)
        if (pose != null) drawCamera(canvas, map.project(pose.position), pose.yawRad, unit)
    }

    private fun drawAxis(canvas: Canvas, a: MapPoint, b: MapPoint, unit: Float) {
        if (a == b) return
        val reach = hypot(width.toFloat(), height.toFloat())
        canvas.save()
        canvas.translate(a.x, a.y)
        canvas.rotate(Math.toDegrees(atan2(b.y - a.y, b.x - a.x).toDouble()).toFloat())
        // In this rotated frame +Y is RIGHT of A -> B. Shade the opposite half.
        paint.color = 0x66EA4858
        when (legalSide) {
            LegalSide.RIGHT -> canvas.drawRect(-reach, -reach, reach, 0f, paint)
            LegalSide.LEFT -> canvas.drawRect(-reach, 0f, reach, reach, paint)
            else -> Unit
        }
        paint.color = Color.LTGRAY
        paint.strokeWidth = 1.5f * unit
        canvas.drawLine(-reach, 0f, reach, 0f, paint)
        canvas.restore()
    }

    private fun drawActor(canvas: Canvas, point: MapPoint, label: String, unit: Float) {
        paint.color = Color.WHITE
        canvas.drawCircle(point.x, point.y, 10 * unit, paint)
        paint.color = Color.BLACK
        paint.textSize = 13 * unit
        canvas.drawText(label, point.x, point.y - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private fun drawCamera(canvas: Canvas, point: MapPoint, yaw: Double, unit: Float) {
        val direction = headingVector(yaw)
        canvas.save()
        canvas.translate(point.x, point.y)
        canvas.scale(unit, unit)
        paint.color = warning.color
        paint.strokeWidth = 2.5f
        val dx = direction.x
        val dy = direction.y
        canvas.drawLine(0f, 0f, 20 * dx, 20 * dy, paint)
        canvas.drawLine(20 * dx, 20 * dy, 14 * dx - 4 * dy, 14 * dy + 4 * dx, paint)
        canvas.drawLine(20 * dx, 20 * dy, 14 * dx + 4 * dy, 14 * dy - 4 * dx, paint)
        paint.color = Color.BLACK
        canvas.drawCircle(0f, 0f, 7f, paint)
        paint.color = warning.color
        canvas.drawCircle(0f, 0f, 5.5f, paint)
        canvas.restore()
    }
}
