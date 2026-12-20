package com.framelock.app.memory

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.widget.ImageView
import com.framelock.core.model.FrameSubject

internal class ReferenceGhost(context: Context) : ImageView(context) {
    var subject: FrameSubject? = null
        set(value) { field=value; invalidate() }
    private val border=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=0xff45cbff.toInt()
        style=Paint.Style.STROKE
        strokeWidth=3f
    }
    private val rect=RectF()
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val region=subject ?: return
        val image=drawable ?: return
        rect.set(
            (region.left*image.intrinsicWidth).toFloat(),(region.top*image.intrinsicHeight).toFloat(),
            (region.right*image.intrinsicWidth).toFloat(),(region.bottom*image.intrinsicHeight).toFloat()
        )
        imageMatrix.mapRect(rect)
        canvas.drawRect(rect,border)
    }
}
