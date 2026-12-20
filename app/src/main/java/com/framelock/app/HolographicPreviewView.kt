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
    constructor(context:Context):this(context,"medium")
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

    private val tunnel=example?.let { movementTunnel(it.opticalPath) }.orEmpty()
    private val second=shotId in setOf("dialogue","master","two_shot","group","reverse")
    private val fixed=start.spatial()
    private val lens=Vector3(0.0,0.0,-.45)
    private val offsets=arrayOf(Vector3(-.15,-.2,-.45),Vector3(.15,-.2,-.45),
        Vector3(.15,.2,-.45),Vector3(-.15,.2,-.45))
    private val signs=doubleArrayOf(-1.0,1.0)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val extent=max(4.0,abs(start.z)+abs(start.x)+1.0).toFloat()
        val scale = min(width/max(6.4f,extent*1.6f),height/max(4.3f,extent))
        val cosine=cos(angle)
        val sine=sin(angle)
        fun px(x:Double,z:Double)=width*.5f+(x*cosine-z*sine).toFloat()*scale
        fun py(x:Double,y:Double,z:Double)=height*.65f+((x*sine+z*cosine)*.48-y*.87).toFloat()*scale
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
            val head=base+Vector3(0.0,height*.94,0.0)
            paint.color=color
            canvas.drawCircle(px(head.x,head.z),py(head.x,head.y,head.z),scale*.11f,paint)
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
        line(camera.position,camera.world(lens),lime)
        var last=camera.world(offsets.last())
        for(offset in offsets) {
            val corner=camera.world(offset)
            line(camera.position,corner,lime)
            line(last,corner,lime)
            last=corner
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
