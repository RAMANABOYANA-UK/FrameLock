package com.framelock.app.ar.gl

import androidx.core.graphics.withSave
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
        val axis=dominantDockAxis(e)
        canvas.drawCircle(cx,cy,radius,paint)
        paint.color=if(e.verified) 0xffffa126.toInt() else 0xffffba52.toInt()
        val dx=(e.local.x/.16).coerceIn(-1.0,1.0).toFloat()*radius
        val dy=(-e.local.y/.16).coerceIn(-1.0,1.0).toFloat()*radius
        val scale=(1+e.local.z/.45).coerceIn(.45,1.55).toFloat()
        when(axis) {
            DockAxis.LATERAL -> {
                canvas.drawLine(cx-radius,cy,cx+radius,cy,paint)
                canvas.drawCircle(cx+dx,cy,radius*.22f,paint)
            }
            DockAxis.HEIGHT -> {
                canvas.drawLine(cx,cy-radius,cx,cy+radius,paint)
                canvas.drawCircle(cx,cy+dy,radius*.22f,paint)
            }
            DockAxis.DEPTH -> canvas.drawCircle(cx,cy,radius*scale,paint)
            DockAxis.YAW, DockAxis.PITCH, DockAxis.ROLL -> {
                val angle = when(axis) {
                    DockAxis.YAW -> e.yawRad
                    DockAxis.PITCH -> e.pitchRad
                    else -> e.rollRad
                }
                val base = if(axis==DockAxis.PITCH) 0f else -90f
                canvas.drawArc(cx-radius,cy-radius,cx+radius,cy+radius,base,
                    (Math.toDegrees(angle)*3).toFloat().coerceIn(-150f,150f),false,paint)
                canvas.withSave {
                    canvas.rotate((base+90+Math.toDegrees(angle)).toFloat(),cx,cy)
                    canvas.drawLine(cx-radius*.6f,cy,cx+radius*.6f,cy,paint)
                }
            }
            DockAxis.CENTER -> {
                canvas.drawCircle(cx,cy,radius*.92f,paint)
                if(e.verified) {
                    canvas.drawLine(cx-radius*.3f,cy,cx-radius*.08f,cy+radius*.23f,paint)
                    canvas.drawLine(cx-radius*.08f,cy+radius*.23f,cx+radius*.37f,cy-radius*.27f,paint)
                }
            }
        }
    }
}
