package com.framelock.app.ghost

import android.content.Context
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.RectF

internal class FaceMeshOverlay(context:Context) {
    private val mesh by lazy {
        runCatching { context.assets.open("canonical_face_model.obj").bufferedReader().use { parseFaceMesh(it.readText()) } }.getOrNull()
    }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private data class GeometryKey(val mirrored:Boolean,val target:HeadPose,val center:GhostPoint,val height:Float)
    private data class Geometry(val key:GeometryKey,val positions:FloatArray,val uv:FloatArray,val colors:IntArray,val indices:ShortArray)
    private val geometry=java.util.WeakHashMap<ViewCapture,Geometry>()

    /** API 29+ hardware Canvas supports vertices; software Canvas is also used by the debug sweep. */
    fun draw(canvas:Canvas,capture:ViewCapture,mirrored:Boolean,target:HeadPose,center:GhostPoint,height:Float,opacity:Float):Boolean {
        val model=mesh ?: return false
        val sourcePose=capture.faceMatrix?.let(::headPose) ?: return false
        if(capture.meshLandmarks.size<468 || capture.image.isRecycled || opacity<=0f) return false
        if(capture.meshLandmarks.take(468).any { !it.x.isFinite() || !it.y.isFinite() }) return false
        val key=GeometryKey(mirrored,target,center,height)
        val cached=geometry[capture]?.takeIf { it.key==key } ?: run {
            val projected=projectFace(model,target,center,height,mirrored,sourcePose)
            val positions=FloatArray(936)
            val uv=FloatArray(936)
            val colors=IntArray(468)
            for(i in 0 until 468) {
                positions[2*i]=projected.points[i].x
                positions[2*i+1]=projected.points[i].y
                val lm=capture.meshLandmarks[i]
                uv[2*i]=lm.x*capture.image.width
                uv[2*i+1]=lm.y*capture.image.height
                val alpha=if(i in model.boundary) 0 else 255
                colors[i]=(alpha shl 24) or 0x00ffffff
            }
            val indices=projected.triangles.filter { triangle ->
                triangle.indices.all { i -> capture.meshLandmarks[i].let { it.x in 0f..1f && it.y in 0f..1f } }
            }.flatMap { it.indices }.map(Int::toShort).toShortArray()
            Geometry(key,positions,uv,colors,indices).also { geometry[capture]=it }
        }
        if(cached.indices.isEmpty()) return false
        paint.shader=BitmapShader(capture.image,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
        paint.alpha=(opacity.coerceIn(0f,1f)*255).toInt()
        try {
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES,cached.positions.size,cached.positions,0,cached.uv,0,cached.colors,0,cached.indices,0,cached.indices.size,paint)
        } finally { paint.shader=null }
        return true
    }

    /** Reuses the real head as the outline and textures the face with the same mesh path. */
    fun drawSweepFrame(canvas:Canvas,views:List<ViewCapture>,yaw:Float):Boolean {
        val choice=meshChoice(views.map { it.yaw },yaw) ?: return false
        val primary=views[choice.primary]
        if(primary.image.isRecycled) return false
        val slot=GhostSlot("A",.5f,.45f,.45f,yaw)
        val anchor=if(choice.primaryMirrored) 1-primary.anchorX else primary.anchorX
        val rect=ghostPlacement(slot,canvas.width.toFloat(),canvas.height.toFloat(),primary.image.width,primary.image.height,
            anchor,primary.anchorY,primary.faceHeightPx) ?: return false
        canvas.save()
        if(choice.primaryMirrored) canvas.scale(-1f,1f,(rect.left+rect.right)/2,(rect.top+rect.bottom)/2)
        canvas.drawBitmap(primary.image,null,RectF(rect.left,rect.top,rect.right,rect.bottom),null)
        canvas.restore()
        val target=HeadPose(yaw,0f,0f)
        val center=GhostPoint(slot.cx*canvas.width,slot.cy*canvas.height)
        val height=slot.faceHeight*canvas.height
        val secondary=choice.secondary?.let { views[it] }
        val a=draw(canvas,primary,choice.primaryMirrored,target,center,height,meshOpacity(choice.deltaDeg,150)*choice.weight)
        val b=secondary?.let { draw(canvas,it,choice.secondaryMirrored,target,center,height,meshOpacity(choice.deltaDeg,150)*(1-choice.weight)) } ?: false
        return a || b
    }
}
