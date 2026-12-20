package com.framelock.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.framelock.app.ar.gl.*
import com.framelock.core.model.Vec2
import kotlin.math.*

/** Procedural instructional scene in invented coordinates, independent of live tracking. */
internal class HolographicPreviewView(context: Context, private val shotId: String) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth=2f*resources.displayMetrics.density }
    private var angle = -.65
    private var touchX = 0f
    private var started = SystemClock.uptimeMillis()
    constructor(context:Context):this(context,"medium")
    private val start = when (shotId) {
        "low_angle","ground_level","worm_eye" -> GuidePose(0.0,.55,2.1,0.0,.35)
        "high_angle","birds_eye" -> GuidePose(0.0,2.2,2.1,0.0,-.45)
        "close_up","extreme_close_up","macro" -> GuidePose(0.0,1.5,.85,0.0,0.0)
        else -> GuidePose(0.0,1.45,2.1,0.0,0.0)
    }
    private val example = route(shotId,start,start,Vec2(0.0,0.0))
    private val path = example?.opticalPath?.takeIf { it.size>1 }?.let { CinematicPath(it.map { pose -> pose.spatial() }) }

    private val tunnel=example?.let { movementTunnel(it.opticalPath) }.orEmpty()
    private val second=shotId in setOf("dialogue","master","two_shot","group","reverse")
    private val fixed=start.spatial()
    private val lens=Vector3(0.0,0.0,-.45)
    private val offsets=arrayOf(Vector3(-.15,-.2,-.45),Vector3(.15,-.2,-.45),
        Vector3(.15,.2,-.45),Vector3(-.15,.2,-.45))
    private val signs=doubleArrayOf(-1.0,1.0)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale=min(width/6.4f,height/4.3f)
        val c=cos(angle)
        val s=sin(angle)
        fun px(x:Double,z:Double)=width*.5f+(x*c-z*s).toFloat()*scale
        fun py(x:Double,y:Double,z:Double)=height*.65f+((x*s+z*c)*.48-y*.87).toFloat()*scale
        fun segment(x:Double,y:Double,z:Double,u:Double,v:Double,w:Double,color:Int) {
            paint.color=color
            canvas.drawLine(px(x,z),py(x,y,z),px(u,w),py(u,v,w),paint)
        }
        fun line(a:Vector3,b:Vector3,color:Int)=segment(a.x,a.y,a.z,b.x,b.y,b.z,color)
        val faint=0xff514942.toInt()
        val lime=0xffffa126.toInt()
        val white=0xfffaf9f6.toInt()
        for(n in -3..3) {
            val p=n*.5
            segment(-1.5,0.0,p+.5,1.5,0.0,p+.5,faint)
            segment(p,0.0,-1.0,p,0.0,2.0,faint)
        }
        fun mannequin(x:Double,z:Double,color:Int,phone:Vector3?=null) {
            val hip=1.65*.48
            val shoulder=1.65*.79
            segment(x,hip,z,x,shoulder,z,color)
            for(sign in signs) {
                val side=x+sign*.18
                segment(x,shoulder,z,side,shoulder,z,color)
                segment(x,hip,z,x+sign*.15,0.0,z,color)
                segment(side,shoulder,z,phone?.x ?: (x+sign*.22),phone?.y ?: hip,phone?.z ?: z,color)
            }
            canvas.drawCircle(px(x,z),py(x,1.65*.94,z),scale*.11f,paint)
        }
        mannequin(0.0,0.0,white)
        if(second) mannequin(.65,0.0,white)
        tunnel.forEach { ring ->
            ring.points.indices.forEach { i -> line(ring.points[i],ring.points[(i+1)%ring.points.size],faint) }
        }
        val fraction=((SystemClock.uptimeMillis()-started)%5000)/5000.0
        val camera=path?.timed(fraction,1.0,Pacing.SMOOTH) ?: fixed
        mannequin(camera.position.x,camera.position.z+.22,lime,camera.position)
        line(camera.position,camera.world(lens),lime)
        var last=camera.world(offsets.last())
        for(offset in offsets) {
            val corner=camera.world(offset)
            line(camera.position,corner,lime)
            line(last,corner,lime)
            last=corner
        }
        postInvalidateDelayed(40)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { touchX=event.x; parent.requestDisallowInterceptTouchEvent(true); return true }
            MotionEvent.ACTION_MOVE -> { angle+=(event.x-touchX)*.012; touchX=event.x; invalidate(); return true }
            MotionEvent.ACTION_UP -> { parent.requestDisallowInterceptTouchEvent(false); performClick(); return true }
            MotionEvent.ACTION_CANCEL -> { parent.requestDisallowInterceptTouchEvent(false); return true }
        }
        return super.onTouchEvent(event)
    }
    override fun performClick(): Boolean {
        super.performClick()
        started=SystemClock.uptimeMillis()
        return true
    }
}
