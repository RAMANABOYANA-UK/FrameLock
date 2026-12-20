package com.framelock.app.vision

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** Preview-only image-space face outline and suggested composition. */
internal class SubjectGeometryView(context: Context): View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE
        strokeWidth=1.5f*resources.displayMetrics.density
    }
    private var geometry:SubjectGeometry?=null
    private var body:BodyGeometry?=null
    private var fullBody=false
    private var target:SubjectRegion?=null
    private val path=Path()
    init { visibility=INVISIBLE; isClickable=false; importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun update(observed:SubjectGeometry?,suggested:SubjectRegion?,observedBody:BodyGeometry?=null,bodyTarget:Boolean=false) {
        geometry=observed
        body=observedBody
        fullBody=bodyTarget
        target=suggested
        visibility=if(suggested==null) INVISIBLE else VISIBLE
        invalidate()
    }

    override fun onDraw(canvas:Canvas) {
        val expected=target ?: return
        paint.color=0x99ffffff.toInt()
        if(fullBody) canvas.drawRoundRect(expected.left*width,expected.top*height,expected.right*width,expected.bottom*height,
            width*.08f,width*.08f,paint)
        else canvas.drawOval(expected.left*width,expected.top*height,expected.right*width,expected.bottom*height,paint)
        paint.color=0xff65deff.toInt()
        geometry?.let { measured ->
            path.reset()
            measured.contour.forEachIndexed { index,p ->
                if(index==0) path.moveTo(p.x*width,p.y*height) else path.lineTo(p.x*width,p.y*height)
            }
            path.close()
            canvas.drawPath(path,paint)
            measured.eyes?.let { (a,b) -> canvas.drawLine(a.x*width,a.y*height,b.x*width,b.y*height,paint) }
        }
        val skeleton=if(fullBody) body?.segments.orEmpty() else listOfNotNull(body?.shoulders)
        skeleton.forEach { (a,b) -> canvas.drawLine(a.x*width,a.y*height,b.x*width,b.y*height,paint) }
        val measured=if(fullBody) body?.fullBounds else geometry?.bounds
        if(measured==null) return
        if(fullBody) canvas.drawRect(measured.left*width,measured.top*height,measured.right*width,measured.bottom*height,paint)
        val a=measured.center
        val b=expected.center
        if(subjectAlignment(measured,expected)==false) {
            paint.color=0xffffba52.toInt()
            canvas.drawLine(a.x*width,a.y*height,b.x*width,b.y*height,paint)
            val fraction=(android.os.SystemClock.uptimeMillis()%1200)/1200f
            canvas.drawCircle((a.x+(b.x-a.x)*fraction)*width,(a.y+(b.y-a.y)*fraction)*height,4*resources.displayMetrics.density,paint)
            postInvalidateDelayed(50)
        }
    }
}
