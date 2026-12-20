package com.framelock.app.vision

import kotlin.math.hypot

internal data class SubjectRegion(val left: Float,val top: Float,val right: Float,val bottom: Float) {
    val center get() = Mark((left+right)/2,(top+bottom)/2)
    val height get() = bottom-top
}

/** Display-normalized image evidence, independent of AR world coordinates. */
internal data class SubjectGeometry(val bounds: SubjectRegion,val contour: List<Mark>,val eyes: Pair<Mark,Mark>?)

internal data class VisibleLandmark(val point:Mark,val visibility:Float,val presence:Float)
internal data class BodyGeometry(val segments:List<Pair<Mark,Mark>>,val shoulders:Pair<Mark,Mark>?,val fullBounds:SubjectRegion?,
    val landmarks:List<VisibleLandmark> = emptyList(),val visiblePoints:List<Mark?> = emptyList())

internal val bodyLinks=listOf(11 to 12,11 to 13,13 to 15,12 to 14,14 to 16,11 to 23,12 to 24,23 to 24,
    23 to 25,25 to 27,27 to 29,29 to 31,24 to 26,26 to 28,28 to 30,30 to 32)

/** A partial skeleton includes only individually visible, confidently detected points. */
internal fun bodyGeometry(landmarks:List<VisibleLandmark>,rotation:Int,transform:FloatArray):BodyGeometry? {
    if(landmarks.size!=33) return null
    val points=landmarks.map { p ->
        if(p.visibility>=.65f && p.presence>=.65f && p.point.x in 0f..1f && p.point.y in 0f..1f)
            imageToView(p.point,rotation,transform) else null
    }
    fun pair(a:Int,b:Int):Pair<Mark,Mark>? = points[a]?.let { left -> points[b]?.let { right -> left to right } }
    val segments=bodyLinks.mapNotNull { (a,b) -> pair(a,b) }
    if(segments.isEmpty()) return null
    val required=listOf(0,11,12,23,24,25,26,27,28,31,32)
    val bounds=if(required.all { points[it]!=null }) {
        val visible=points.filterNotNull()
        SubjectRegion(visible.minOf { it.x },visible.minOf { it.y },visible.maxOf { it.x },visible.maxOf { it.y })
            .takeIf { it.height>.15f }
    } else null
    return BodyGeometry(segments,pair(11,12),bounds,landmarks,points)
}

internal fun targetBodyRegion(guide:Guide):SubjectRegion? =
    if(guide.shape==Shape.BODY) SubjectRegion(.27f,.12f,.73f,.91f) else null

internal fun subjectGeometry(landmarks: List<Mark>, rotation: Int, transform: FloatArray): SubjectGeometry? {
    if(landmarks.size < 468) return null
    // A clipped or malformed face is not suitable for measuring its visible bounds.
    val points = landmarks.map {
        if(it.x !in 0f..1f || it.y !in 0f..1f) return null
        imageToView(it,rotation,transform) ?: return null
    }
    val bounds = SubjectRegion(points.minOf { it.x },points.minOf { it.y },points.maxOf { it.x },points.maxOf { it.y })
    if(bounds.height < .025f || bounds.right-bounds.left<.025f) return null
    val outline = listOf(10,338,297,332,284,251,389,356,454,323,361,288,397,365,379,378,400,377,152,
        148,176,149,150,136,172,58,132,127,234,93,162,21,54,103,67,109)
    return SubjectGeometry(bounds,outline.map(points::get),points[33] to points[263])
}

internal fun targetFaceRegion(guide: Guide): SubjectRegion? {
    val height = when(guide.shape) {
        Shape.FACE -> .39f
        Shape.PORTRAIT -> .23f
        Shape.BODY -> .12f
        else -> return null
    }
    val center = guide.target
    return SubjectRegion(center.x-height*.32f,center.y-height/2,center.x+height*.32f,center.y+height/2)
}

internal fun subjectAlignment(measured: SubjectRegion?, target: SubjectRegion?): Boolean? {
    if(measured==null || target==null) return null
    val a=measured.center
    val b=target.center
    return hypot(a.x-b.x,a.y-b.y)<=.08f && kotlin.math.abs(measured.height-target.height)<=target.height*.35f
}
