package com.framelock.app

import androidx.core.graphics.withTranslation
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import com.framelock.app.ar.ActorPositions
import com.framelock.core.model.CameraPose
import com.framelock.core.model.LegalSide
import kotlin.math.atan2
import kotlin.math.hypot
import com.framelock.app.ar.gl.*
import kotlin.math.cos
import kotlin.math.sin

internal class MiniMapView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        strokeCap = Paint.Cap.ROUND
    }
    private var actors = ActorPositions()
    private var camera: CameraPose? = null
    private var legalSide: LegalSide? = null
    private var warning = LineWarning.GREY
    var route:com.framelock.app.ar.gl.Route?=null
        set(value) { field=value;refreshMap();invalidate() }
    var lightMarks:List<com.framelock.app.vision.SpatialLightMark> = emptyList()
        set(value) { field=value;refreshMap();invalidate() }
    private var single = false
    private var isometric=false
    private var azimuth=0.0
    private var zoom=1.0
    fun recenter() { azimuth=0.0; zoom=1.0; invalidate() }
    init {
        contentDescription="Spatial map. Tap to switch top-down and isometric views."
        setOnClickListener { isometric=!isometric; recenter() }
        setOnLongClickListener { if(isometric) { azimuth+=Math.PI/4; invalidate(); true } else false }
    }
    private val scaleDetector=android.view.ScaleGestureDetector(context,object:android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector:android.view.ScaleGestureDetector):Boolean {
                zoom=(zoom*detector.scaleFactor).coerceIn(.6,2.0)
                invalidate()
                return true
            }
        })
    override fun dispatchTouchEvent(event:android.view.MotionEvent):Boolean {
        scaleDetector.onTouchEvent(event)
        return super.dispatchTouchEvent(event)
    }

    fun update(positions: ActorPositions, pose: CameraPose?, side: LegalSide?, color: LineWarning,
               singleSubject: Boolean = false) {
        single = singleSubject
        actors = positions
        camera = pose
        legalSide = side
        warning = color
        refreshMap()
        invalidate()
    }

    private var projection:MapProjection?=null
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        super.onSizeChanged(w,h,oldw,oldh)
        refreshMap()
    }
    private fun refreshMap() {
        val a=actors.a ?: return
        val b=actors.b
        val pose=camera
        val unit=minOf(width,height)/150f
        if(width<=0 || height<=0) return
        projection = MapProjection(a, b ?: a, pose?.position, width.toFloat(), height.toFloat(), 23 * unit,
            route?.let { (it.path+it.traveled).map { p -> p.point().position } }.orEmpty()+lightMarks.map { it.pose.point().position })
    }

    override fun onDraw(canvas: Canvas) {
        val unit = minOf(width, height) / 150f
        canvas.clipRect(0, 0, width, height)
        val a = actors.a
        val b = actors.b
        val marks=lightMarks.takeIf { camera?.trackingState==com.framelock.core.model.TrackingState.TRACKING }.orEmpty()
        if (a == null || (!single && b == null)) {
            if(marks.isNotEmpty()) {
                val first=marks.first().pose.point().position
                val map=MapProjection(first,first,camera?.position,width.toFloat(),height.toFloat(),23*unit,
                    marks.map { it.pose.point().position })
                drawLightMarks(canvas,map,marks,unit)
                return
            }
            paint.color = Color.LTGRAY
            paint.textSize = 13 * unit
            canvas.drawText(if (single) "Place subject" else "Place both actors", width / 2f, height / 2f + 4 * unit, paint)
            return
        }

        val pose = camera
        if(isometric && route!=null) {
            drawMiniature(canvas,route!!,pose)
            return
        }
        val map=projection ?: return
        route?.let { r ->
            for (path in listOf(r.path,r.traveled)) {
                paint.color=if(path===r.traveled) 0xffffa126.toInt() else if(r.deviating) 0xffff6240.toInt() else Color.WHITE
                paint.strokeWidth=2f*unit
                var previous:MapPoint?=null
                for (point in path) {
                    val next=map.project(point.point().position)
                    previous?.let { canvas.drawLine(it.x,it.y,next.x,next.y,paint) }
                    previous=next
                }
            }
        }
        val first = map.project(a)
        if (!single && b != null) {
            val second = map.project(b)
            drawAxis(canvas, first, second, unit)
            drawActor(canvas, second, "B", unit)
        }
        drawActor(canvas, first, if (single) "S" else "A", unit)
        drawLightMarks(canvas,map,marks,unit)
        if (pose != null) drawCamera(canvas, map.project(pose.position), pose.yawRad, unit)
    }

    private fun drawLightMarks(canvas:Canvas,map:MapProjection,marks:List<com.framelock.app.vision.SpatialLightMark>,unit:Float) {
        for(mark in marks) {
            val p=map.project(mark.pose.point().position)
            paint.color=if(mark.preferred) 0xffd9ff4f.toInt() else if(mark.clipped || mark.dark) 0xffffba52.toInt() else Color.CYAN
            canvas.drawCircle(p.x,p.y,5*unit,paint)
            paint.strokeWidth=1.5f*unit
            canvas.drawLine(p.x,p.y,p.x+sin(mark.pose.yaw).toFloat()*12*unit,p.y-cos(mark.pose.yaw).toFloat()*12*unit,paint)
        }
    }

    private fun drawMiniature(canvas:Canvas,r:Route,pose:CameraPose?) {
        val ground=r.sceneAnchors
        val marks=lightMarks.takeIf { pose?.trackingState==com.framelock.core.model.TrackingState.TRACKING }.orEmpty()
        val points=r.path.map { it.spatial().position }+r.traveled.map { it.spatial().position }+ground+marks.map { it.pose.spatial().position }
        val focus=points.reduce(Vector3::plus)*(1.0/points.size)
        fun raw(v:Vector3):Pair<Double,Double> {
            val p=v-focus
            val x=cos(azimuth)*p.x-sin(azimuth)*p.z
            val z=sin(azimuth)*p.x+cos(azimuth)*p.z
            return (x-z)*.707 to ((x+z)*.36-p.y*.80)
        }
        val span=points.maxOf { val p=raw(it); maxOf(kotlin.math.abs(p.first),kotlin.math.abs(p.second)) }.coerceAtLeast(.3)
        val scale=minOf(width,height)*.38/span*zoom
        fun map(v:Vector3):MapPoint { val p=raw(v); return MapPoint((width/2+p.first*scale).toFloat(),(height/2+p.second*scale).toFloat()) }
        fun line(a:Vector3,b:Vector3,color:Int) {
            val p=map(a); val q=map(b)
            paint.color=color
            paint.strokeWidth=2f
            canvas.drawLine(p.x,p.y,q.x,q.y,paint)
        }
        r.path.zipWithNext().forEach { line(it.first.spatial().position,it.second.spatial().position,Color.WHITE) }
        r.traveled.zipWithNext().forEach { line(it.first.spatial().position,it.second.spatial().position,0xffffa126.toInt()) }
        ground.forEachIndexed { i,v ->
            val p=map(v)
            drawActor(canvas,p,if(i==0) "A" else "B",minOf(width,height)/150f)
        }
        if(ground.size==2) line(ground[0],ground[1],Color.LTGRAY)
        marks.forEach { mark ->
            val p=mark.pose.spatial()
            val at=map(p.position)
            val color=if(mark.preferred) 0xffd9ff4f.toInt() else if(mark.clipped || mark.dark) 0xffffba52.toInt() else Color.CYAN
            paint.color=color
            canvas.drawCircle(at.x,at.y,4f,paint)
            line(p.position,p.world(Vector3(0.0,0.0,-.35)),color)
        }
        val target=r.rig ?: r.goal.spatial()
        val eye=map(target.position)
        paint.color=0xffffa126.toInt()
        canvas.drawCircle(eye.x,eye.y,5f,paint)
        line(target.position,target.world(Vector3(0.0,0.0,-.4)),0xffffa126.toInt())
        pose?.takeIf { it.trackingState==com.framelock.core.model.TrackingState.TRACKING }?.let {
            val live=it.guide().spatial()
            line(live.position,live.world(Vector3(0.0,0.0,-.4)),0xffffa126.toInt())
        }
        paint.color=Color.LTGRAY
        paint.textSize=12f*resources.displayMetrics.density
        canvas.drawText("3D path",width/2f,height-10f,paint)
    }

    private fun drawAxis(canvas: Canvas, a: MapPoint, b: MapPoint, unit: Float) {
        if (a == b) return
        val reach = hypot(width.toFloat(), height.toFloat())
        canvas.withTranslation(a.x, a.y) {
            canvas.rotate(Math.toDegrees(atan2(b.y - a.y, b.x - a.x).toDouble()).toFloat())
            // In this rotated frame +Y is RIGHT of A -> B. Shade the opposite half.
            paint.color = 0x66EA4858
            when (legalSide) {
                LegalSide.RIGHT -> canvas.drawRect(-reach, -reach, reach, 0f, paint)
                LegalSide.LEFT -> canvas.drawRect(-reach, 0f, reach, reach, paint)
                else -> Unit
            }
            paint.color = Color.LTGRAY
            paint.strokeWidth = 1.5f * unit
            canvas.drawLine(-reach, 0f, reach, 0f, paint)
        }
    }

    private fun drawActor(canvas: Canvas, point: MapPoint, label: String, unit: Float) {
        paint.color = Color.WHITE
        canvas.drawCircle(point.x, point.y, 10 * unit, paint)
        paint.color = Color.BLACK
        paint.textSize = 13 * unit
        canvas.drawText(label, point.x, point.y - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private fun drawCamera(canvas: Canvas, point: MapPoint, yaw: Double, unit: Float) {
        val direction = headingVector(yaw)
        canvas.withTranslation(point.x, point.y) {
            canvas.scale(unit, unit)
            paint.color = warning.color
            paint.strokeWidth = 2.5f
            val dx = direction.x
            val dy = direction.y
            canvas.drawLine(0f, 0f, 20 * dx, 20 * dy, paint)
            canvas.drawLine(20 * dx, 20 * dy, 14 * dx - 4 * dy, 14 * dy + 4 * dx, paint)
            canvas.drawLine(20 * dx, 20 * dy, 14 * dx + 4 * dy, 14 * dy - 4 * dx, paint)
            paint.color = Color.BLACK
            canvas.drawCircle(0f, 0f, 7f, paint)
            paint.color = warning.color
            canvas.drawCircle(0f, 0f, 5.5f, paint)
        }
    }
}
