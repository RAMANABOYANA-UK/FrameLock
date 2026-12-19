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
    val body:BodySignature?=null)

/** This view is composed over the TextureView. It is never a Camera2 output surface. */
internal class PersonGhostView(context:Context,private val slots:List<GhostSlot>,private val onTap:(Float,Float)->Unit):View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val lime=0xffd9ff4f.toInt()
    private val cyan=0xff65deff.toInt()
    private var people=emptyList<LockedPerson>()
    private var faces=emptyList<FaceBox>()
    var acceptTouches=false
    var backgroundLuma=emptyMap<Int,Float>()
    var homography:FloatArray?=null
    var spatial=false

    init { visibility=GONE; isClickable=true; contentDescription="Person Ghost. Tap a visible face to lock it." }

    fun render(locked:List<LockedPerson>,observed:List<FaceBox>) { people=locked; faces=observed; invalidate() }

    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        canvas.save()
        homography?.let { values -> canvas.concat(android.graphics.Matrix().apply { setValues(values) }) }
        for(person in people) {
            val slot=slots.getOrNull(person.index) ?: continue
            if(person.image.isRecycled) continue
            if(spatial) continue // The GL renderer owns the world-space texture.
            val placement=ghostPlacement(slot,width.toFloat(),height.toFloat(),person.image.width,person.image.height,
                person.anchorX,person.anchorY,person.faceHeightPx) ?: continue
            val rect=RectF(placement.left,placement.top,placement.right,placement.bottom)
            val luminance=backgroundLuma[person.index] ?: .5f
            paint.style=Paint.Style.FILL
            // A colored alpha silhouette behind the bitmap produces a visible edge cue.
            if(person.matched || luminance>.65f || luminance<.25f) {
                paint.colorFilter=PorterDuffColorFilter(if(person.matched) lime else if(luminance>.65f) 0xff172022.toInt() else 0xffe8ecee.toInt(),PorterDuff.Mode.SRC_IN)
                paint.alpha=if(person.matched) 220 else 90
                val offset=2f*resources.displayMetrics.density
                for((dx,dy) in listOf(-offset to 0f,offset to 0f,0f to -offset,0f to offset)) {
                    canvas.save(); canvas.translate(dx,dy); canvas.drawBitmap(person.image,null,rect,paint); canvas.restore()
                }
            }
            paint.colorFilter=if(slot.rearView) PorterDuffColorFilter(0xffc0c7c9.toInt(),PorterDuff.Mode.SRC_IN) else null
            paint.alpha=if(luminance>.65f) 155 else if(luminance<.25f) 95 else 120
            canvas.drawBitmap(person.image,null,rect,paint)
            paint.colorFilter=null
            paint.alpha=255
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
            canvas.drawOval(x-h*.65f,y-h,x+h*.65f,y+h,paint)
            paint.style=Paint.Style.FILL
            canvas.drawText(slot.role,x+h*.65f+5f,y-h,paint)
        }
        canvas.restore()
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
