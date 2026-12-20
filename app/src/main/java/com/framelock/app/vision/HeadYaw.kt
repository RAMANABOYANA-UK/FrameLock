package com.framelock.app.vision

import kotlin.math.atan2

internal const val HEAD_YAW_SIGN=1.0
internal fun extractHeadYaw(matrix:FloatArray):Double? {
    if(matrix.size<16 || !matrix[8].isFinite() || !matrix[10].isFinite()) return null
    return Math.toDegrees(atan2(matrix[8].toDouble(),matrix[10].toDouble()))*HEAD_YAW_SIGN
}
