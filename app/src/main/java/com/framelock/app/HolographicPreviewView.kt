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
    private val subject = Vector3(0.0,0.0,0.0)
    private val start = when (shotId) {
        "low_angle","ground_level","worm_eye" -> GuidePose(0.0,.55,2.1,0.0,.35)
        "high_angle","birds_eye" -> GuidePose(0.0,2.2,2.1,0.0,-.45)
        "close_up","extreme_close_up","macro" -> GuidePose(0.0,1.5,.85,0.0,0.0)
        else -> GuidePose(0.0,1.45,2.1,0.0,0.0)
    }
    private val example = route(shotId,start,start,Vec2(0.0,0.0))
    private val path = example?.opticalPath?.takeIf { it.size>1 }?.let { CinematicPath(it.map { pose -> pose.spatial() }) }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = min(width/6.4f,height/4.3f)
        fun project(p:Vector3):Pair<Float,Float> {
            val x=p.x*cos(angle)-p.z*sin(angle)
            val z=p.x*sin(angle)+p.z*cos(angle)
            return width*.5f+x.toFloat()*scale to height*.65f+(z*.48-p.y*.87).toFloat()*scale
        }
        fun line(a:Vector3,b:Vector3,color:Int) {
            val (x,y)=project(a); val (u,v)=project(b)
            paint.color=color
            canvas.drawLine(x,y,u,v,paint)
        }
        val faint = 0xff405052.toInt()
        val lime = 0xffd9ff4f.toInt()
        val white = 0xffdbe6ef.toInt()
        for(n in -3..3) {
            val p=n*.5
            line(Vector3(-1.5,0.0,p+.5),Vector3(1.5,0.0,p+.5),faint)
            line(Vector3(p,0.0,-1.0),Vector3(p,0.0,2.0),faint)
        }
        fun mannequin(base:Vector3, height:Double,color:Int, phone:Vector3?=null) {
            val hip=base+Vector3(0.0,height*.48,0.0)
            val shoulder=base+Vector3(0.0,height*.79,0.0)
            line(hip,shoulder,color)
            for(sign in listOf(-1.0,1.0)) {
                val side=shoulder+Vector3(sign*.18,0.0,0.0)
                line(shoulder,side,color)
                line(hip,base+Vector3(sign*.15,0.0,0.0),color)
                line(side,phone ?: base+Vector3(sign*.22,height*.48,0.0),color)
            }
            val (x,y)=project(base+Vector3(0.0,height*.94,0.0))
            paint.color=color
            canvas.drawCircle(x,y,scale*.11f,paint)
        }
        mannequin(subject,1.65,white)
        if(shotId in setOf("dialogue","master","two_shot","group","reverse")) mannequin(Vector3(.65,0.0,0.0),1.65,white)
        example?.let { plan -> movementTunnel(plan.opticalPath).forEach { ring ->
            ring.points.indices.forEach { i -> line(ring.points[i],ring.points[(i+1)%ring.points.size],faint) }
        } }
        val fraction=((SystemClock.uptimeMillis()-started)%5000)/5000.0
        val camera=path?.timed(fraction,1.0,Pacing.SMOOTH) ?: start.spatial()
        val base=Vector3(camera.position.x,0.0,camera.position.z+.22)
        mannequin(base,1.65,lime,camera.position)
        val end=camera.world(Vector3(0.0,0.0,-.45))
        line(camera.position,end,lime)
        val corners=listOf(-1.0 to -1.0,1.0 to -1.0,1.0 to 1.0,-1.0 to 1.0).map { (x,y) ->
            camera.world(Vector3(x*.15,y*.2,-.45))
        }
        corners.indices.forEach { i ->
            line(camera.position,corners[i],lime)
            line(corners[i],corners[(i+1)%4],lime)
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
