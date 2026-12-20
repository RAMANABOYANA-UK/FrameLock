package com.framelock.app

import androidx.core.graphics.withSave
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import com.framelock.core.model.*
import kotlin.math.*

internal object FrameLockStyle {
    const val background = 0xff10100f.toInt()
    const val surface = 0xff201f1e.toInt()
    const val raised = 0xff302e2b.toInt()
    const val blue = 0xffffa126.toInt()
    const val muted = 0xffc7c5c1.toInt()
    const val white = 0xfff6f7f3.toInt()

    fun rounded(color: Int, radius: Float = 20f): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius * resourcesDensity
        if (color == surface || color == raised) setStroke(resourcesDensity.toInt().coerceAtLeast(1), 0x30ffffff)
    }

    private var resourcesDensity = 1f
    fun init(context: Context) { resourcesDensity = context.resources.displayMetrics.density }
}

internal fun friendlyDescription(shot: ShotType): String = when (shot.id) {
    "static" -> "Hold your phone steady while your subject moves."
    "pan" -> "Slowly turn your phone from one side to the other."
    "tilt" -> "Move your camera view upward or downward."
    "dolly_in" -> "Walk slowly toward your subject."
    "dolly_out" -> "Move slowly away from your subject."
    "arc", "drone_orbit" -> if (shot.id == "arc") "Move around your subject in a smooth curve." else "Learn how aerial cameras circle a scene."
    "tracking" -> "Follow a moving subject with your camera."
    "pedestal" -> "Raise or lower your phone without tilting it."
    "rack_focus" -> "Shift attention from something nearby to something farther away."
    "dolly_zoom" -> "Move the camera while adjusting zoom to create a dramatic perspective effect."
    "close_up", "extreme_close_up", "macro" -> "Move closer to emphasize an expression or a small detail."
    "wide", "extreme_wide", "master" -> "Show your subject with more of the surrounding scene."
    "full" -> "Show your subject from head to toe."
    "medium", "medium_wide", "medium_close_up" -> "Frame your subject from a comfortable, expressive distance."
    "over_the_shoulder" -> "Frame one person over another person's shoulder."
    "two_shot" -> "Keep two people together in the same frame."
    "reaction" -> "Capture a person's response to what is happening."
    "insert" -> "Show an important object or small action."
    "high_angle", "birds_eye" -> "Look down on your subject to show the scene from above."
    "low_angle", "worm_eye" -> "Look up at your subject to make the view feel bold."
    "eye_level" -> "Meet your subject at eye height."
    "dutch" -> "Tilt the frame for a deliberately unsettled feeling."
    "time_lapse" -> "Learn how a long event can be shown in a short clip."
    "slow_motion" -> "Learn how slow motion changes the feeling of a moment."
    "long_exposure" -> "Learn how a long exposure records light and movement."
    "vertical_safe_zones" -> "Keep important details clear of social video overlays."
    "symmetry" -> "Place matching shapes evenly around the center."
    "thirds" -> "Place your subject away from the center for a balanced frame."
    "leading_lines" -> "Use lines in the scene to lead the viewer's eye."
    "negative_space" -> "Leave open space around your subject."
    else -> when (shot.category) {
        ShotCategory.SIZE -> "Choose how much of your subject and surroundings to show."
        ShotCategory.ANGLE -> "Try a different viewpoint to change the feeling of the scene."
        ShotCategory.FRAMING -> "Arrange people and details to guide attention."
        ShotCategory.MOVEMENT -> "Move the camera with a clear, deliberate purpose."
        ShotCategory.COMPOSITION -> "Arrange the scene to guide the viewer's eye."
        ShotCategory.SPECIAL -> "Explore this technique as a filmmaking lesson."
    }
}

internal fun whenToUse(shot: ShotType): String = when (shot.id) {
    "static" -> "Use it when the action or expression is the focus."
    "pan" -> "Use it to reveal a wider scene or follow action across the view."
    "tilt" -> "Use it to reveal height, from a face to a building or landscape."
    "dolly_in" -> "Use it to bring attention closer to a person or detail."
    "dolly_out" -> "Use it to reveal where a moment is happening."
    "arc", "drone_orbit" -> "Use it to show the shape and depth around a subject."
    "tracking" -> "Use it when a person or object moves through the scene."
    "pedestal" -> "Use it to change viewpoint height while keeping the frame level."
    "close_up", "extreme_close_up", "macro" -> "Use it when a small expression or detail carries the moment."
    "wide", "extreme_wide", "master" -> "Use it to introduce a place and show how the subject fits into it."
    "over_the_shoulder" -> "Use it to make a conversation feel like the viewer is there."
    "thirds", "symmetry", "leading_lines", "negative_space" -> "Use it to guide attention to the most important part of the frame."
    else -> "Use it when this framing or movement helps tell the moment clearly."
}

internal fun guidanceLabel(shot: ShotType): String = when {
    shot.id == "drone_orbit" -> "Learn only · Aerial camera"
    shot.id in setOf("slow_motion", "time_lapse", "long_exposure", "rack_focus", "dolly_zoom") -> "Learn only"
    shot.guidanceLevel == GuidanceLevel.LIVE -> "Live guided"
    shot.guidanceLevel == GuidanceLevel.FRAMING_GUIDE -> "Guided practice"
    else -> "Learn only"
}

internal fun shotDifficulty(shot: ShotType): String = when (shot.id) {
    "static", "pan", "tilt", "wide", "medium", "close_up" -> "Beginner"
    "dolly_in", "dolly_out", "tracking", "two_shot" -> "Creator"
    else -> "Advanced"
}

/** Pure filtering used by the two-column shot browser. */
internal fun filterShots(
    shots: List<ShotType>, query: String, category: ShotCategory?, difficulty: String, guidance: String
): List<ShotType> {
    val term = query.trim().lowercase()
    return shots.filter { shot ->
        (category == null || shot.category == category) &&
            (difficulty == "All levels" || shotDifficulty(shot) == difficulty) &&
            (guidance == "Any guidance" || guidanceLabel(shot).startsWith(guidance)) &&
            (term.isEmpty() || listOf(shot.name, friendlyDescription(shot), shot.category.name).any { it.lowercase().contains(term) })
    }
}

internal class ShotIllustrationView(context: Context, private val shotId: String) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    constructor(context:Context):this(context,"medium")
    private val arrowPath=Path()
    private var phase = 0f
    private var lastTime = 0L
    init { contentDescription = "Animated illustration showing ${shotId.replace('_', ' ')} camera movement" }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val width = width.toFloat()
        val height = height.toFloat()

        val scale = minOf(1f, height / (180f * density))
        val density = this.density * scale
        val cx = width * .52f
        val cy = height * .32f
        val t = phase
        paint.color = 0xfffaf9f6.toInt()
        paint.style = Paint.Style.FILL
        val subjectScale = when (shotId) {
            "dolly_in" -> .72f + t * .35f
            "dolly_out" -> 1.05f - t * .3f
            "close_up", "extreme_close_up", "macro" -> 1.25f
            "wide", "extreme_wide" -> .65f
            else -> .86f
        }
        canvas.drawCircle(cx, cy, 15f * density * subjectScale, paint)
        if (shotId == "over_the_shoulder") {
            paint.color = 0xffaaa59d.toInt()
            canvas.drawCircle(cx - 30f * density, cy + 12f * density, 21f * density, paint)
        }

        val (phoneX, phoneY) = when (shotId) {
            "pan" -> width * .22f to height * .76f
            "tilt" -> width * .5f to height * .76f
            "dolly_in" -> (width * .52f) to height * (.78f - .20f * t)
            "dolly_out" -> (width * .52f) to height * (.58f + .20f * t)
            "arc" -> (cx + cos(t * 2 * PI).toFloat() * width * .31f) to (cy + sin(t * 2 * PI).toFloat() * height * .23f)
            "tracking" -> (cx + (t - .5f) * width * .36f) to height * .76f
            "whip_pan" -> (width * (.12f + t * .76f)) to height * .76f
            "pedestal" -> width * .5f to (height * (.88f - .14f * (0.5f - cos(t * 2 * PI).toFloat() / 2f)))
            "handheld" -> (width * .5f + sin(t * 2 * PI).toFloat() * 4f * density) to (height * .76f + cos(t * 4 * PI).toFloat() * 3f * density)
            else -> width * .5f to height * .76f
        }
        paint.color = FrameLockStyle.blue
        paint.strokeWidth = 2f * density
        paint.style = Paint.Style.STROKE
        when (shotId) {
            "pan" -> canvas.drawArc(width * .16f, height * .59f, width * .84f, height * .94f, 205f, 120f, false, paint)
            "tilt" -> canvas.drawArc(cx - 52f * density, height * .51f, cx + 52f * density, height * .86f, 210f, 95f, false, paint)
            "arc" -> canvas.drawCircle(cx, cy + 18f * density, width * .32f, paint)
            "tracking" -> canvas.drawLine(width * .12f, height * .86f, width * .84f, height * .86f, paint)
            "dolly_in", "dolly_out" -> canvas.drawLine(width * .5f, height * .91f, width * .5f, height * .54f, paint)
            "whip_pan" -> canvas.drawLine(width * .12f, height * .86f, width * .84f, height * .86f, paint)
            "pedestal" -> canvas.drawLine(width * .5f, height * .9f, width * .5f, height * .55f, paint)
            "thirds", "rule_of_thirds" -> {
                canvas.drawLine(width / 3f, height * .12f, width / 3f, height * .68f, paint)
                canvas.drawLine(width * 2f / 3f, height * .12f, width * 2f / 3f, height * .68f, paint)
                canvas.drawLine(width * .1f, height * .3f, width * .9f, height * .3f, paint)
                canvas.drawLine(width * .1f, height * .52f, width * .9f, height * .52f, paint)
            }
            "symmetry", "centered" -> canvas.drawLine(cx, height * .12f, cx, height * .72f, paint)
            "leading_lines" -> {
                canvas.drawLine(width * .12f, height * .72f, cx, cy, paint)
                canvas.drawLine(width * .88f, height * .72f, cx, cy, paint)
            }
            else -> Unit
        }
        paint.style = Paint.Style.FILL
        paint.color = FrameLockStyle.blue
        canvas.withSave {
            if (shotId == "pan" || shotId == "tilt") canvas.rotate(55f * sin(t * PI * 2).toFloat(), phoneX, phoneY)
            canvas.drawLine(phoneX, phoneY - 5f * density, cx, cy + 18f * density, paint)
            val dx = cx - phoneX
            val dy = cy + 18f * density - phoneY
            val angle = atan2(dy, dx)
            val tip = 7f * density
            val path = arrowPath.apply {
                rewind()
                moveTo(cx, cy + 18f * density)
                lineTo(cx - tip * cos(angle - .55f), cy + 18f * density - tip * sin(angle - .55f))
                lineTo(cx - tip * cos(angle + .55f), cy + 18f * density - tip * sin(angle + .55f))
                close()
            }
            canvas.drawPath(path, paint)
            paint.color = FrameLockStyle.blue
            canvas.drawRoundRect(phoneX - 10f * density, phoneY - 15f * density, phoneX + 10f * density, phoneY + 15f * density, 5f * density, 5f * density, paint)
        }
        paint.color = FrameLockStyle.white
        paint.textSize = 11f * density
        canvas.drawText("SUBJECT", cx - 26f * density, cy - 23f * density, paint)
        canvas.drawText("PHONE", phoneX - 19f * density, minOf(phoneY + 30f * density, height - 4f * density), paint)
        val now = android.os.SystemClock.uptimeMillis()
        if (isShown && shotId in setOf("pan","tilt","arc","tracking","handheld","whip_pan","pedestal","dolly_in","dolly_out")) {
            if (lastTime != 0L) phase = (phase + (now - lastTime) / 4000f) % 1f
            lastTime = now
            postInvalidateOnAnimation()
        }
    }
}

internal fun styledText(context: Context, value: String, size: Float, color: Int = FrameLockStyle.white, bold: Boolean = false) =
    TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        gravity = Gravity.CENTER_VERTICAL
    }
