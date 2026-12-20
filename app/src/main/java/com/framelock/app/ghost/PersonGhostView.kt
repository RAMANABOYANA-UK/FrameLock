package com.framelock.app.ghost

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View

internal data class LockedPerson(val index:Int,val image:Bitmap,val anchorX:Float,val anchorY:Float,val faceHeightPx:Float,
    val lastFace:LiveFace?,val lastSeenMs:Long,val matchSinceMs:Long?=null,val matched:Boolean=false,
    val track:TrackState?=null,val landmarks:List<GhostPoint> = emptyList(),val errors:List<Float> = emptyList(),
    val world:WorldBillboard?=null,val mask:FloatArray?=null,val capturedFace:LiveFace?=null,
    val body:BodySignature?=null,val views:List<ViewCapture> = emptyList(),
    val defaultPose:BodyPoseTarget?=null,val poseTarget:BodyPoseTarget?=null,val bodyHeightInFaces:Float=0f,
    val poseEvaluation:PoseEvaluation?=null)

/** This view is composed over the TextureView. It is never a Camera2 output surface. */
internal class PersonGhostView(context:Context,private val slots:List<GhostSlot>,private val onTap:(Float,Float)->Unit):View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val lime=0xffd9ff4f.toInt()
    private val meshOverlay=FaceMeshOverlay(context.applicationContext)
    private val meshStarted=mutableMapOf<Int,Long>()
    private val cyan=0xff65deff.toInt()
    private var people=emptyList<LockedPerson>()
    private var faces=emptyList<FaceBox>()
    var acceptTouches=false
    var backgroundLuma=emptyMap<Int,Float>()
    var homography:FloatArray?=null
    var spatial=false
    var meshEnabled=true
    var scanFilled:Set<Int>?=null

    init { visibility=GONE; isClickable=true; contentDescription="Person Ghost. Tap a visible face to lock it." }

    fun render(locked:List<LockedPerson>,observed:List<FaceBox>) { meshStarted.keys.retainAll(locked.map { it.index }.toSet()); people=locked; faces=observed; invalidate() }

    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        canvas.save()
        homography?.let { values -> canvas.concat(android.graphics.Matrix().apply { setValues(values) }) }
        for(person in people) {
            val slot=slots.getOrNull(person.index) ?: continue
            if(person.image.isRecycled) continue
            if(spatial) continue // The GL renderer owns the world-space texture.
            val views=person.views
            val choice=chooseViews(views.map { it.yaw },slot.yawDeg)
            val primary=choice?.let { views[it.primary] }
            val secondary=choice?.secondary?.let { views[it] }
            val source=primary?.image ?: person.image
            val flip=choice?.primaryMirrored==true
            fun rect(v:ViewCapture?,mirrored:Boolean):RectF? {
                val image=v?.image ?: person.image
                val anchor=v?.anchorX ?: person.anchorX
                return ghostPlacement(slot,width.toFloat(),height.toFloat(),image.width,image.height,
                    if(mirrored) 1-anchor else anchor,v?.anchorY ?: person.anchorY,v?.faceHeightPx ?: person.faceHeightPx)
                    ?.let { RectF(it.left,it.top,it.right,it.bottom) }
            }
            val rect=rect(primary,flip) ?: continue
            fun draw(image:Bitmap,r:RectF,mirror:Boolean) {
                canvas.save()
                if(mirror) canvas.scale(-1f,1f,r.centerX(),r.centerY())
                canvas.drawBitmap(image,null,r,paint)
                canvas.restore()
            }
            fun points(v:ViewCapture,r:RectF,mirror:Boolean)=(if(mirror) mirrorLandmarks(v.landmarks) else v.landmarks)
                .map { GhostPoint(r.left+it.x*r.width(),r.top+it.y*r.height()) }
            val luminance=backgroundLuma[person.index] ?: .5f
            paint.style=Paint.Style.FILL
            // A colored alpha silhouette behind the bitmap produces a visible edge cue.
            if(person.matched || luminance>.65f || luminance<.25f) {
                paint.colorFilter=PorterDuffColorFilter(if(person.matched) lime else if(luminance>.65f) 0xff172022.toInt() else 0xffe8ecee.toInt(),PorterDuff.Mode.SRC_IN)
                paint.alpha=if(person.matched) 220 else 90
                val offset=2f*resources.displayMetrics.density
                for((dx,dy) in listOf(-offset to 0f,offset to 0f,0f to -offset,0f to offset)) {
                    canvas.save(); canvas.translate(dx,dy); draw(source,rect,flip); canvas.restore()
                }
            }
            paint.colorFilter=if(slot.rearView) PorterDuffColorFilter(0xffc0c7c9.toInt(),PorterDuff.Mode.SRC_IN) else null
            val opacity=if(luminance>.65f) 155 else if(luminance<.25f) 95 else 120
            val meshChoice=if(meshEnabled && !slot.rearView && android.os.Build.VERSION.SDK_INT>=29 &&
                primary!=null && primary.meshLandmarks.size>=468 && primary.faceMatrix!=null) meshChoice(views.map { it.yaw },slot.yawDeg) else null
            val now=android.os.SystemClock.uptimeMillis()
            val meshMix=if(meshChoice!=null) {
                val start=meshStarted.getOrPut(person.index) { now }
                if(now-start<150) postInvalidateOnAnimation()
                meshOpacity(meshChoice.deltaDeg,now-start)
            } else { meshStarted.remove(person.index); 0f }
            val secondaryRect=secondary?.let { rect(it,choice?.secondaryMirrored==true) }
            val transform=if(primary!=null && secondary!=null && secondaryRect!=null)
                similarity(points(secondary,secondaryRect,choice?.secondaryMirrored==true),points(primary,rect,flip)) else null
            val secondaryWeight=if(transform!=null) (1-(choice?.weight ?: 1f))*(1-meshMix) else 0f
            paint.alpha=(opacity*(1-secondaryWeight)).toInt()
            draw(source,rect,flip)
            if(transform!=null && secondary!=null && secondaryRect!=null && secondaryWeight>0f) {
                canvas.save()
                val c=kotlin.math.cos(transform.angle)*transform.scale
                val s=kotlin.math.sin(transform.angle)*transform.scale
                canvas.concat(android.graphics.Matrix().apply { setValues(floatArrayOf(c,-s,transform.translationX,s,c,transform.translationY,0f,0f,1f)) })
                paint.alpha=(opacity*secondaryWeight).toInt()
                draw(secondary.image,secondaryRect,choice?.secondaryMirrored==true)
                canvas.restore()
            }
            paint.colorFilter=null
            paint.alpha=255
            var meshDrawn=false
            if(meshChoice!=null && primary!=null && meshMix>0f) {
                val alpha=meshMix*opacity/255f
                val center=GhostPoint(slot.cx*width,slot.cy*height)
                val target=HeadPose(slot.yawDeg,slot.pitchDeg,slot.rollDeg)
                val h=slot.faceHeight*height
                val second=meshChoice.secondary?.let { views[it] }?.takeIf { it.meshLandmarks.size>=468 && it.faceMatrix!=null }
                val weight=if(second==null) 1f else meshChoice.weight
                meshDrawn=meshOverlay.draw(canvas,primary,flip,target,center,h,alpha*weight)
                if(second!=null) meshDrawn=meshOverlay.draw(canvas,second,meshChoice.secondaryMirrored,target,center,h,alpha*(1-weight)) || meshDrawn
            }
            if(meshDrawn) {
                paint.color=0xffe8ecee.toInt()
                paint.textSize=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,11f,resources.displayMetrics)
                canvas.drawText("Approximate face mesh",rect.left.coerceAtLeast(8f),rect.top.coerceAtLeast(24f)+paint.textSize*1.3f,paint)
            }
            if(choice!=null && (choice.deltaDeg>15 || choice.primaryMirrored || choice.secondaryMirrored)) {
                paint.color=0xffe8ecee.toInt()
                paint.textSize=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,11f,resources.displayMetrics)
                val label=if(choice.deltaDeg>15) "Closest captured angle: ${kotlin.math.round(choice.nearestYaw).toInt()}°" else "Captured view"
                canvas.drawText(label+if(choice.primaryMirrored || choice.secondaryMirrored) " · mirrored" else "",rect.left.coerceAtLeast(8f),rect.top.coerceAtLeast(24f),paint)
            }
            person.poseTarget?.let { target ->
                val segments=poseSegments(target,slot,person.bodyHeightInFaces,width.toFloat(),height.toFloat())
                paint.color=if(person.poseEvaluation?.matches==true && person.matched) lime else cyan
                paint.strokeWidth=2f*resources.displayMetrics.density
                paint.style=Paint.Style.STROKE
                for((a,b) in segments) canvas.drawLine(a.x,a.y,b.x,b.y,paint)
                paint.style=Paint.Style.FILL
                val radius=2.8f*resources.displayMetrics.density
                segments.flatMap { listOf(it.first,it.second) }.distinct().forEach { p -> canvas.drawCircle(p.x,p.y,radius,paint) }
            }
            person.lastFace?.yawDeg?.let { yaw ->
                paint.color=cyan; paint.style=Paint.Style.STROKE; paint.strokeWidth=2f
                val x=slot.cx*width; val y=slot.cy*height; val r=slot.faceHeight*height*.6f
                canvas.drawArc(x-r,y-r,x+r,y+r,180f+yaw,slot.yawDeg-yaw,false,paint)
                paint.style=Paint.Style.FILL
            }
        }
        paint.strokeWidth=2f*resources.displayMetrics.density
        paint.color=0xffe8ecee.toInt()
        paint.textSize=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,13f,resources.displayMetrics)
        for(slot in slots) {
            if(spatial) continue
            val current=people.firstOrNull { it.index==slots.indexOf(slot) }
            paint.color=if(current?.matched==true) lime else 0xccffffff.toInt()
            paint.style=Paint.Style.STROKE
            val x=slot.cx*width; val y=slot.cy*height
            val h=slot.faceHeight*height/2
            if (current == null) {
                // Instructional shoulders and eye line only. Cyan remains reserved for observations.
                paint.color=0x36ffffff
                paint.style=Paint.Style.FILL
                canvas.drawOval(x-h*.65f,y-h,x+h*.65f,y+h,paint)
                canvas.drawOval(x-1.65f*h,y+h,x+1.65f*h,y+3.4f*h,paint)
                paint.style=Paint.Style.STROKE
                paint.color=0xccffffff.toInt()
                canvas.drawArc(x-1.65f*h,y+h,x+1.65f*h,y+3.4f*h,195f,150f,false,paint)
                if (!slot.rearView) {
                    val gaze=x+h*(slot.yawDeg/90f).coerceIn(-.55f,.55f)
                    canvas.drawLine(gaze-.35f*h,y-.12f*h,gaze+.35f*h,y-.12f*h,paint)
                    if (slot.yawDeg!=0f) {
                        val side=if(slot.yawDeg>0) 1 else -1
                        canvas.drawLine(x+side*.7f*h,y,x+side*1.05f*h,y,paint)
                        canvas.drawLine(x+side*.9f*h,y-.15f*h,x+side*1.05f*h,y,paint)
                        canvas.drawLine(x+side*.9f*h,y+.15f*h,x+side*1.05f*h,y,paint)
                    }
                }
            }
            canvas.drawOval(x-h*.65f,y-h,x+h*.65f,y+h,paint)
            paint.style=Paint.Style.FILL
            canvas.drawText(slot.role,x+h*.65f+5f,y-h,paint)
        }
        canvas.restore()
        scanFilled?.let { filled ->
            paint.style=Paint.Style.FILL
            val r=24f*resources.displayMetrics.density
            val cx=width*.5f; val cy=r+12f
            scanBins.forEachIndexed { i,bin ->
                val angle=i*2*Math.PI/scanBins.size-Math.PI/2
                paint.color=if(bin in filled) lime else 0xff7e8585.toInt()
                canvas.drawCircle(cx+(r*kotlin.math.cos(angle)).toFloat(),cy+(r*kotlin.math.sin(angle)).toFloat(),5f*resources.displayMetrics.density,paint)
            }
        }
        paint.color=cyan
        paint.style=Paint.Style.STROKE
        for(face in faces) canvas.drawRect(face.left*width,face.top*height,face.right*width,face.bottom*height,paint)
        paint.style=Paint.Style.FILL
    }

    override fun onTouchEvent(event:MotionEvent):Boolean {
        if(!acceptTouches) return false
        if(event.actionMasked==MotionEvent.ACTION_UP && width>0 && height>0) {
            onTap(event.x/width,event.y/height)
            performClick()
        }
        return true
    }

    override fun performClick():Boolean { super.performClick(); return true }
}
