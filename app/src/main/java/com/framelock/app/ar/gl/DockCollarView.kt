package com.framelock.app.ar.gl

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/** Screen-space relative alignment indicator, used only when close to the world-space collar. */
internal class DockCollarView(context:Context):View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE; strokeWidth=2f*resources.displayMetrics.density }
    var error:DockError?=null
        set(value) {
            field=value
            visibility=if(value==null) INVISIBLE else VISIBLE
            invalidate()
        }
    init { visibility=INVISIBLE; isClickable=false; importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:Canvas) {
        val e=error ?: return
        val cx=width*.5f
        val cy=height*.5f
        val radius=minOf(width,height)*.30f
        paint.color=Color.WHITE
        canvas.drawCircle(cx,cy,radius,paint)
        canvas.drawLine(cx-radius,cy,cx+radius,cy,paint)
        canvas.drawLine(cx,cy-radius,cx,cy+radius,paint)
        paint.color=if(e.verified) 0xffd9ff4f.toInt() else 0xffffba52.toInt()
        val dx=(e.local.x/.16).coerceIn(-1.0,1.0).toFloat()*radius
        val dy=(-e.local.y/.16).coerceIn(-1.0,1.0).toFloat()*radius
        val scale=(1+e.local.z/.45).coerceIn(.45,1.55).toFloat()
        canvas.save()
        canvas.translate(cx+dx,cy+dy)
        canvas.rotate(Math.toDegrees(e.rollRad).toFloat())
        canvas.drawRect(-radius*.45f*scale,-radius*.7f*scale,radius*.45f*scale,radius*.7f*scale,paint)
        canvas.drawLine(0f,0f,(e.yawRad/.4).coerceIn(-1.0,1.0).toFloat()*radius,
            (-e.pitchRad/.4).coerceIn(-1.0,1.0).toFloat()*radius,paint)
        canvas.restore()
    }
}
