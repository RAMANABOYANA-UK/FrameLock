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
import com.framelock.app.vision.InstructionalSubject
import com.framelock.app.vision.ShotVisualRecipe
import kotlin.math.*

/** Procedural instructional scene in invented coordinates, independent of live tracking. */
internal class HolographicPreviewView(context: Context, private val shotId: String,
                                      private val recipe:ShotVisualRecipe?=null) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth=2f*resources.displayMetrics.density }
    private var angle = -.65
    private var touchX = 0f
    private var dragged=false
    private var started = SystemClock.uptimeMillis()
    var speedMultiplier=1.0
        set(value) { if(field!=value) { field=value; started=SystemClock.uptimeMillis(); invalidate() } }
    private val subject = Vector3(0.0,0.0,0.0)
    private val start = recipe?.start ?: when (shotId) {
        "low_angle","ground_level","worm_eye" -> GuidePose(0.0,.55,2.1,0.0,.35)
        "high_angle","birds_eye" -> GuidePose(0.0,2.2,2.1,0.0,-.45)
        "close_up","extreme_close_up","macro" -> GuidePose(0.0,1.5,.85,0.0,0.0)
        else -> GuidePose(0.0,1.45,2.1,0.0,0.0)
    }
    private val example = route(recipe?.movementId ?: shotId,start,start,Vec2(0.0,0.0))
    private val path = example?.opticalPath?.takeIf { it.size>1 }?.let { CinematicPath(it.map { pose -> pose.spatial(recipe?.roll ?: 0.0) }) }
    private val rings=example?.let { movementTunnel(it.opticalPath) }.orEmpty()
    private val animated=path?.let { it.length>.05 || (it.at(0.0).rotation.inverse()*it.at(1.0).rotation).angle()>.01 }==true

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val extent=max(4.0,abs(start.z)+abs(start.x)+1.0).toFloat()
        val scale = min(width/max(6.4f,extent*1.6f),height/max(4.3f,extent))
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
        fun mannequin(base:Vector3, height:Double,color:Int, phone:Vector3?=null,stride:Double=0.0) {
            val hip=base+Vector3(0.0,height*.48,0.0)
            val shoulder=base+Vector3(0.0,height*.79,0.0)
            line(hip,shoulder,color)
            for(sign in listOf(-1.0,1.0)) {
                val side=shoulder+Vector3(sign*.18,0.0,0.0)
                line(shoulder,side,color)
                val foot=base+Vector3(sign*.15,0.0,sign*stride)
                val knee=(hip+foot)*.5+Vector3(0.0,0.0,-abs(stride)*.35)
                line(hip,knee,color)
                line(knee,foot,color)
                val hand=phone ?: base+Vector3(sign*.22,height*.48,0.0)
                val elbow=(side+hand)*.5+Vector3(sign*.07,-.14,0.0)
                line(side,elbow,color); line(elbow,hand,color)
            }
            val (x,y)=project(base+Vector3(0.0,height*.94,0.0))
            paint.color=color
            canvas.drawCircle(x,y,scale*.11f,paint)
        }
        when(recipe?.subject) {
            InstructionalSubject.PRODUCT -> {
                val lower=listOf(Vector3(-.25,.65,-.25),Vector3(.25,.65,-.25),Vector3(.25,.65,.25),Vector3(-.25,.65,.25))
                for(i in lower.indices) {
                    val a=lower[i]; val b=lower[(i+1)%4]; val up=Vector3(0.0,.4,0.0)
                    line(a,b,white); line(a+up,b+up,white); line(a,a+up,white)
                    line(a,a.copy(y=0.0),faint)
                }
            }
            InstructionalSubject.ENVIRONMENT -> {
                line(Vector3(-1.3,0.0,0.0),Vector3(0.0,1.7,0.0),white)
                line(Vector3(0.0,1.7,0.0),Vector3(1.3,0.0,0.0),white)
            }
            InstructionalSubject.PAIR,InstructionalSubject.GROUP -> {
                mannequin(Vector3(-.5,0.0,0.0),1.65,white)
                mannequin(Vector3(.5,0.0,0.0),1.65,white)
                if(recipe?.subject==InstructionalSubject.GROUP) mannequin(Vector3(0.0,0.0,-.5),1.65,white)
            }
            else -> mannequin(subject,1.65,white)
        }
        rings.forEach { ring ->
            ring.points.indices.forEach { i -> line(ring.points[i],ring.points[(i+1)%ring.points.size],faint) }
        }
        val elapsed=(SystemClock.uptimeMillis()-started)*speedMultiplier
        val fraction=(elapsed%5000)/5000.0
        val camera=path?.timed(fraction,1.0,Pacing.SMOOTH) ?: start.spatial()
        val base=Vector3(camera.position.x,0.0,camera.position.z+.22)
        val stride=if((path?.length ?: 0.0)>.05) .18*sin(elapsed/1000*PI*2) else 0.0
        mannequin(base,1.65,lime,camera.position,stride)
        val end=camera.world(Vector3(0.0,0.0,-.45))
        line(camera.position,end,lime)
        val corners=listOf(-1.0 to -1.0,1.0 to -1.0,1.0 to 1.0,-1.0 to 1.0).map { (x,y) ->
            camera.world(Vector3(x*.15,y*.2,-.45))
        }
        corners.indices.forEach { i ->
            line(camera.position,corners[i],lime)
            line(corners[i],corners[(i+1)%4],lime)
        }
        if(animated) postInvalidateDelayed(40)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { touchX=event.x; dragged=false; parent.requestDisallowInterceptTouchEvent(true); return true }
            MotionEvent.ACTION_MOVE -> { if(abs(event.x-touchX)>1f) dragged=true; angle+=(event.x-touchX)*.012; touchX=event.x; invalidate(); return true }
            MotionEvent.ACTION_UP -> { parent.requestDisallowInterceptTouchEvent(false); if(!dragged) performClick(); return true }
            MotionEvent.ACTION_CANCEL -> { parent.requestDisallowInterceptTouchEvent(false); return true }
        }
        return super.onTouchEvent(event)
    }
    override fun performClick(): Boolean {
        super.performClick()
        started=SystemClock.uptimeMillis()
        invalidate()
        return true
    }
}
