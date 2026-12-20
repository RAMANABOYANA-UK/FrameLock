package com.framelock.app.ghost

import com.framelock.app.vision.Shape
import com.framelock.app.vision.guideFor
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Where one person's face should sit in the preview for a shot type.
 * All values are fractions of the preview (0..1). yawDeg uses the same sign as
 * MediaPipeEyelineAnalyzer: + = looking screen-right.
 */
internal data class GhostSlot(
    val role: String,
    val cx: Float,
    val cy: Float,
    val faceHeight: Float,
    val yawDeg: Float = 0f,
    val rearView: Boolean = false,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f
)

/** One live face, measured the same way MediaPipeEyelineAnalyzer.observe() measures it. */
internal data class LiveFace(val cx: Float, val cy: Float, val faceHeight: Float, val yawDeg: Float?)

// Landmark-box height as a fraction of frame height, per library shot id.
private val faceHeightById = mapOf(
    "extreme_close_up" to .62f, "close_up" to .40f, "reaction" to .38f,
    "medium_close_up" to .27f, "medium" to .19f, "cowboy" to .12f,
    "medium_wide" to .09f, "full" to .075f, "environmental_portrait" to .07f
)

/** Reuses guideFor() so ghosts line up with the guides FrameLock already draws. Empty = no ghost for this shot. */
internal fun slotsFor(shotTypeId: String): List<GhostSlot> {
    val guide = guideFor(shotTypeId)
    val size = faceHeightById[shotTypeId]
    return when (guide.shape) {
        Shape.FACE -> listOf(GhostSlot("A", guide.target.x, guide.target.y, size ?: .35f))
        Shape.BODY -> listOf(GhostSlot("A", guide.target.x, guide.target.y, size ?: .09f))
        Shape.PORTRAIT -> {
            val yaw = when (shotTypeId) { "profile" -> 75f; "three_quarter" -> 35f; else -> 0f }
            listOf(GhostSlot("A", guide.target.x, guide.target.y, size ?: .20f, yaw, rearView = shotTypeId == "rear_view"))
        }
        Shape.PAIR -> listOf(
            GhostSlot("A", .33f, .36f, size ?: .17f, yawDeg = 25f),
            GhostSlot("B", .67f, .36f, size ?: .17f, yawDeg = -25f)
        )
        Shape.SHOULDER -> listOf(
            GhostSlot("A", .70f, .38f, .30f, rearView = true),   // foreground shoulder, drawn as a silhouette
            GhostSlot("B", .36f, .40f, .15f, yawDeg = 15f)
        )
        else -> emptyList()
    }
}

/** Lower is better. aspect = preview width / height so horizontal and vertical error are comparable. */
internal fun slotError(face: LiveFace, slot: GhostSlot, aspect: Float): Float {
    val position = hypot((face.cx - slot.cx) * aspect, face.cy - slot.cy)
    val size = abs(face.faceHeight - slot.faceHeight) / slot.faceHeight
    val yaw = if (slot.rearView) 0f else face.yawDeg?.let { abs(it - slot.yawDeg) / 90f } ?: 0f
    return position * 3f + size * .5f + yaw * .25f
}

/** Hysteresis: easier to stay matched than to become matched, so the cue does not flicker. */
internal fun isMatch(error: Float, wasMatched: Boolean) = if (wasMatched) error < .20f else error < .13f

internal fun instruction(face: LiveFace, slot: GhostSlot, aspect: Float): String {
    val dx = (slot.cx - face.cx) * aspect
    val dy = slot.cy - face.cy
    val ratio = face.faceHeight / slot.faceHeight
    return when {
        ratio > 1.18f -> "too close, step back"
        ratio < .85f -> "too far, step closer"
        abs(dx) >= abs(dy) && abs(dx) > .03f -> if (dx > 0) "move right" else "move left"
        abs(dy) > .03f -> if (dy > 0) "move down" else "move up"
        else -> face.yawDeg?.takeIf { !slot.rearView && abs(it - slot.yawDeg) > 18f }
            ?.let { if (it > slot.yawDeg) "turn head left" else "turn head right" } ?: "almost there"
    }
}
