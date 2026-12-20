package com.framelock.app.ghost

internal fun maskMean(values:FloatArray,w:Int,h:Int,radius:Int):FloatArray {
    require(w>0 && h>0 && values.size==w*h && radius>=0)
    val stride=w+1
    val integral=DoubleArray(stride*(h+1))
    for(y in 0 until h) {
        var sum=0.0
        for(x in 0 until w) {
            sum+=values[y*w+x]
            integral[(y+1)*stride+x+1]=integral[y*stride+x+1]+sum
        }
    }
    return FloatArray(w*h) { i ->
        val x=i%w; val y=i/w
        val x0=(x-radius).coerceAtLeast(0); val x1=(x+radius+1).coerceAtMost(w)
        val y0=(y-radius).coerceAtLeast(0); val y1=(y+radius+1).coerceAtMost(h)
        ((integral[y1*stride+x1]-integral[y0*stride+x1]-integral[y1*stride+x0]+integral[y0*stride+x0])/
            ((x1-x0)*(y1-y0))).toFloat()
    }
}

/** Guided alpha filtering with a luminance guide and selective hair feathering. */
internal fun refineAlpha(luma:FloatArray,alpha:FloatArray,hair:FloatArray,w:Int,h:Int):FloatArray {
    require(luma.size==alpha.size && alpha.size==hair.size)
    val meanI=maskMean(luma,w,h,8); val meanP=maskMean(alpha,w,h,8)
    val ii=maskMean(FloatArray(luma.size) { luma[it]*luma[it] },w,h,8)
    val ip=maskMean(FloatArray(luma.size) { luma[it]*alpha[it] },w,h,8)
    val a=FloatArray(luma.size) { (ip[it]-meanI[it]*meanP[it])/((ii[it]-meanI[it]*meanI[it]).coerceAtLeast(0f)+.001f) }
    val b=FloatArray(luma.size) { meanP[it]-a[it]*meanI[it] }
    val ma=maskMean(a,w,h,8); val mb=maskMean(b,w,h,8)
    val smooth=maskMean(alpha,w,h,3)
    return FloatArray(alpha.size) { i ->
        val guided=(ma[i]*luma[i]+mb[i]).coerceIn(0f,1f)
        val weight=hair[i].coerceIn(0f,1f)*.35f
        guided*(1-weight)+smooth[i]*weight
    }
}

internal fun temporalMask(current:FloatArray,previous:FloatArray?,motion:Float):FloatArray =
    if(previous==null || previous.size!=current.size || motion>.05f) current.copyOf()
    else FloatArray(current.size) { .6f*current[it]+.4f*previous[it] }

internal fun lockQuality(face:FaceBox,blur:Double,clipped:Float,maxYaw:Float=25f):String? = when {
    face.pose==null || face.jaw==null || (kotlin.math.abs(face.pose.yaw)<=40 && face.blink==null) -> "Wait for clear face measurements"
    kotlin.math.abs(face.pose.yaw)>maxYaw || kotlin.math.abs(face.pose.pitch)>25 -> if(maxYaw==25f) "Face the camera for the cutout" else "Face the requested angle for the cutout"
    kotlin.math.abs(face.pose.yaw)<=40 && (face.blink ?: 1f)>=.4f -> "Open your eyes"
    face.jaw>=.3f -> "Relax your mouth"
    blur<35.0 -> "Hold steady for a sharper image"
    clipped>.25f -> "Adjust the light"
    else -> null
}
