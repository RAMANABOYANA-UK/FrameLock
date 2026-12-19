package com.framelock.app

import com.framelock.core.model.Vec2
import kotlin.math.cos
import kotlin.math.sin

internal data class MapPoint(val x: Float, val y: Float)

// World +X points right and +Z points down. Use one scale to preserve headings.
internal class MapProjection(
    a: Vec2, b: Vec2, camera: Vec2?,
    private val width: Float, private val height: Float, margin: Float,
    route: List<Vec2> = emptyList()
) {
    private val points = listOfNotNull(a, b, camera) + route
    private val left = points.minOf { it.x }
    private val top = points.minOf { it.z }
    private val spanX = points.maxOf { it.x } - left
    private val spanZ = points.maxOf { it.z } - top
    private val scale = minOf(
        (width - 2 * margin) / spanX.coerceAtLeast(1e-6),
        (height - 2 * margin) / spanZ.coerceAtLeast(1e-6)
    )

    fun project(point: Vec2) = MapPoint(
        width / 2 + ((point.x - left - spanX / 2) * scale).toFloat(),
        height / 2 + ((point.z - top - spanZ / 2) * scale).toFloat()
    )
}

internal fun headingVector(yawRad: Double) =
    MapPoint(sin(yawRad).toFloat(), -cos(yawRad).toFloat())
