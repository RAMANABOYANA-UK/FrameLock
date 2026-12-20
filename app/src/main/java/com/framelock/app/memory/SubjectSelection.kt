package com.framelock.app.memory

import androidx.core.graphics.createBitmap
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.framelock.core.model.FrameSubject

internal class SubjectSelection(context: Context, private val bitmap: Bitmap, initial: FrameSubject?) : View(context) {
    constructor(context:Context):this(context,createBitmap(1,1,Bitmap.Config.ARGB_8888),null)
    init { isClickable=true;contentDescription=context.getString(com.framelock.app.R.string.select_region) }
    override fun performClick():Boolean {
        super.performClick()
        region=FrameSubject(.25,.25,.75,.75)
        invalidate()
        return true
    }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val imageRect=RectF()
    var region=initial
        private set
    private var startX=0.0
    private var startY=0.0

    override fun onDraw(canvas: Canvas) {
        val scale=minOf(width.toFloat()/bitmap.width,height.toFloat()/bitmap.height)
        val w=bitmap.width*scale; val h=bitmap.height*scale
        imageRect.set((width-w)/2,(height-h)/2,(width+w)/2,(height+h)/2)
        paint.style=Paint.Style.FILL
        canvas.drawBitmap(bitmap,null,imageRect,paint)
        region?.let {
            paint.style=Paint.Style.STROKE
            paint.color=0xff45cbff.toInt()
            paint.strokeWidth=3f
            canvas.drawRect(imageRect.left+(it.left*imageRect.width()).toFloat(),
                imageRect.top+(it.top*imageRect.height()).toFloat(),
                imageRect.left+(it.right*imageRect.width()).toFloat(),
                imageRect.top+(it.bottom*imageRect.height()).toFloat(),paint)
        }
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if(imageRect.isEmpty) return false
        val x=((event.x-imageRect.left)/imageRect.width()).toDouble().coerceIn(0.0,1.0)
        val y=((event.y-imageRect.top)/imageRect.height()).toDouble().coerceIn(0.0,1.0)
        return when(event.action) {
            MotionEvent.ACTION_DOWN -> { startX=x; startY=y; true }
            MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP -> {
                if(event.action==MotionEvent.ACTION_UP && kotlin.math.abs(x-startX)<.01 && kotlin.math.abs(y-startY)<.01) return performClick()
                region=FrameSubject(minOf(startX,x),minOf(startY,y),maxOf(startX,x),maxOf(startY,y))
                invalidate()
                true
            }
            else -> false
        }
    }
}
