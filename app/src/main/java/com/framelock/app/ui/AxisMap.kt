package com.framelock.app.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.framelock.app.MapPoint
import com.framelock.app.MapProjection
import com.framelock.app.ar.ActorPositions
import com.framelock.app.headingVector
import com.framelock.core.model.CameraPose
import com.framelock.core.model.LegalSide
import com.framelock.core.model.TrackingState
import kotlin.math.atan2

private fun MapPoint.offset() = Offset(x, y)

@Composable
internal fun AxisMap(
    marks: ActorPositions, camera: CameraPose?, legal: LegalSide?,
    tint: Color, modifier: Modifier, path: List<CameraPose> = emptyList(), smooth: Boolean = false
) {
    val a = marks.a ?: return
    val b = marks.b ?: return
    val tracked = camera?.takeIf { it.trackingState == TrackingState.TRACKING }
    // The sample walk has 300 ms steps. Only interpolate the drawing, never the measured path.
    val pose = if (smooth && tracked != null) {
        val spec = tween<Float>(270, easing = LinearEasing)
        val x = animateFloatAsState(tracked.x.toFloat(), spec, label = "Camera x")
        val z = animateFloatAsState(tracked.z.toFloat(), spec, label = "Camera z")
        val yaw = animateFloatAsState(tracked.yawRad.toFloat(), spec, label = "Heading")
        tracked.copy(x = x.value.toDouble(), z = z.value.toDouble(), yawRad = yaw.value.toDouble())
    } else tracked
    val route = remember(path) { path.filter { it.trackingState == TrackingState.TRACKING }.map { it.position } }
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ink.toArgb()
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
    }
    Canvas(modifier.semantics {
        contentDescription = if (pose == null) "Actor positions. Camera tracking unavailable."
            else "Camera and actors A and B, top view. Shaded red indicates the opposite side."
    }) {
        val unit = (size.minDimension / 110f).coerceAtMost(1.38f * density)
        val margin = 20 * unit
        val projection = MapProjection(a, b, pose?.position, size.width, size.height, margin, route)
        val first = projection.project(a).offset()
        val second = projection.project(b).offset()
        val pitch = 12.dp.toPx()
        for (i in 1..(size.width / pitch).toInt()) {
            drawLine(Color.White.copy(.07f), Offset(i * pitch, 0f), Offset(i * pitch, size.height), 1f)
        }
        for (i in 1..(size.height / pitch).toInt()) {
            drawLine(Color.White.copy(.07f), Offset(0f, i * pitch), Offset(size.width, i * pitch), 1f)
        }
        val angle = Math.toDegrees(atan2(second.y - first.y, second.x - first.x).toDouble()).toFloat()
        val reach = size.maxDimension * 2
        rotate(angle, first) {
            if (legal == LegalSide.RIGHT || legal == LegalSide.LEFT) {
                val sign = if (legal == LegalSide.RIGHT) -1 else 1
                drawRect(Brush.verticalGradient(listOf(Coral.copy(.21f), Coral.copy(.015f)),
                    first.y, first.y + sign * size.height * .7f),
                    Offset(first.x - reach, if (sign < 0) first.y - reach else first.y),
                    Size(reach * 2, reach))
            }
            drawLine(Paper.copy(.64f), first - Offset(reach, 0f), first + Offset(reach, 0f),
                1.2f * unit, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * unit, 3 * unit)))
        }
        if (path.size > 1) {
            var previous: Offset? = null
            path.forEach { sample ->
                val point = if (sample.trackingState == TrackingState.TRACKING)
                    projection.project(sample.position).offset() else null
                if (previous != null && point != null) {
                    drawLine(Paper.copy(.65f), previous!!, point, 1.4f * unit, StrokeCap.Round)
                }
                previous = point
            }
        }
        fun actor(point: Offset, name: String) {
            drawCircle(Ink, 11 * unit, point)
            drawCircle(Paper, 9.5f * unit, point)
            paint.textSize = 11.5f * unit
            drawContext.canvas.nativeCanvas.drawText(name, point.x, point.y - (paint.ascent() + paint.descent()) / 2, paint)
        }
        actor(first, "A")
        actor(second, "B")
        if (pose != null) {
            val spot = projection.project(pose.position).offset()
            val direction = headingVector(pose.yawRad)
            val degrees = Math.toDegrees(atan2(direction.x, -direction.y).toDouble()).toFloat()
            translate(spot.x, spot.y) {
                rotate(degrees, Offset.Zero) {
                    val cone = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(-18 * unit, -32 * unit)
                        lineTo(18 * unit, -32 * unit)
                        close()
                    }
                    drawPath(cone, Brush.verticalGradient(listOf(Color.Transparent, tint.copy(.6f)), -32 * unit, 0f))
                    drawCircle(tint.copy(.18f), 12 * unit, Offset.Zero)
                    drawCircle(Ink, 7 * unit, Offset.Zero)
                    drawCircle(tint, 5.3f * unit, Offset.Zero)
                }
            }
        }
    }
}
