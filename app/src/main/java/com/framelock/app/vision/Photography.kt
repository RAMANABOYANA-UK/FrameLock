package com.framelock.app.vision

import com.framelock.app.ar.gl.GuidePose
import kotlin.math.*

internal enum class LightIntent(val title: String, val level: Double, val separation: Double, val side: Double) {
    SOFT("Soft portrait",.62,.10,.04), DRAMA("Dramatic portrait",.42,.22,.30),
    BALANCED("Balanced natural",.52,.0,.05), SILHOUETTE("Silhouette",.16,-.55,.03),
    PRODUCT("Product",.64,.08,.04), SIDE("Side lighting",.50,.06,.35),
    BACK("Backlighting",.42,-.30,.08), HIGH("High key",.78,.0,.04), LOW("Low key",.28,.14,.12)
}

internal data class Appearance(
    val center: Double, val background: Double, val side: Double, val highlights: Double,
    val shadows: Double, val detail: Double, val clutter: Double, val leftMinusRight:Double?=null
) {
    fun penalty(intent: LightIntent) = abs(center-intent.level) +
        .55*abs(center-background-intent.separation) + .45*abs(side-intent.side) +
        highlights + if (intent == LightIntent.SILHOUETTE) 0.0 else shadows*.5

    fun advice(intent: LightIntent): String? = when {
        highlights > .17 -> "Check bright areas for lost detail"
        shadows > .45 && intent !in listOf(LightIntent.SILHOUETTE,LightIntent.LOW) -> "Try more light on the subject"
        center < .32 && background-center > .25 &&
            intent in listOf(LightIntent.SOFT,LightIntent.BALANCED,LightIntent.PRODUCT) ->
            "The centre is dark against the background. Try turning toward the light."
        detail < .012 -> "Check focus or choose a more textured area"
        clutter > .13 && clutter > detail*1.6 -> "Try a simpler background"
        abs(center-background) < .035 -> "Try more separation from the background"
        else -> null
    }
}

// Sample a centered region and the surrounding frame in processed image space.
internal fun measure(image: GrayAnalysisImage, rotation: Int = 0): Appearance? {
    val w = image.width
    val h = image.height
    if (min(w,h)<16) return null
    var center = 0.0
    var outside = 0.0
    var left = 0.0
    var detail = 0.0
    var clutter = 0.0
    var n = 0
    var l = 0
    var m = 0
    var white = 0
    var black = 0
    fun yAt(i: Int) = (image.pixels[i].toInt() and 255)/255.0
    for (y in 1 until h step 2) for (x in 1 until w step 2) {
        val i = y*w+x
        val v = yAt(i)
        val gradient = (abs(v-yAt(i-1))+abs(v-yAt(i-w)))/2
        if (v > .94) white++
        if (v < .06) black++
        if (abs(x-w/2)<w*.2 && abs(y-h/2)<h*.2) {
            center += v
            detail += gradient
            n++
            if (if (rotation%180==0) x<w/2 else y<h/2) { left += v; l++ }
        } else {
            outside += v
            clutter += gradient
            m++
        }
    }
    if (l==0 || n==l || m==0) return null
    val difference=left/l-(center-left)/(n-l)
    val signed=if((rotation+360)%360 in listOf(90,180)) -difference else difference
    return Appearance(center/n,outside/m,abs(difference),
        white.toDouble()/(n+m),black.toDouble()/(n+m),detail/n,clutter/m,signed)
}

internal data class LightPatch(val center:Mark,val highlight:Boolean,val shadow:Boolean)

/** Summarize observed pixels in rotated image coordinates. This does not estimate incident lighting. */
internal fun lightGrid(image:GrayAnalysisImage,rotation:Int):List<LightPatch> {
    if(min(image.width,image.height)<12) return emptyList()
    return (0 until 36).mapNotNull { i ->
        val col=i%6; val row=i/6
        val x0=col*image.width/6; val x1=(col+1)*image.width/6
        val y0=row*image.height/6; val y1=(row+1)*image.height/6
        var bright=0; var dark=0; var count=0
        for(y in y0 until y1 step 2) for(x in x0 until x1 step 2) {
            val value=image.pixels[y*image.width+x].toInt() and 255
            if(value>=240) bright++
            if(value<=15) dark++
            count++
        }
        if(count==0) return@mapNotNull null
        val u=(col+.5f)/6
        val v=(row+.5f)/6
        val point=when((rotation+360)%360) {
            90 -> Mark(1-v,u); 180 -> Mark(1-u,1-v); 270 -> Mark(v,1-u); else -> Mark(u,v)
        }
        LightPatch(point,bright.toDouble()/count>.25,dark.toDouble()/count>.5)
    }
}

internal data class Observation(val image: Appearance, val pose: GuidePose?, val camera: String,
    val time: Long, val exposure: Double?, val epoch: String, val wb: Int? = null, val focus: Int? = null,
    val captureTimestampNs: Long? = null,val lightingGrid:List<LightPatch> = emptyList())

internal data class SpatialLightMark(val pose: GuidePose, val index: Int, val preferred: Boolean,
    val clipped: Boolean, val dark: Boolean,val epoch:String)

internal class LightScout {
    val samples = mutableListOf<Observation>()
    fun add(sample: Observation): Boolean {
        if (sample.epoch.isNotEmpty() && sample.pose == null) return false
        if (sample.exposure != null && (!sample.exposure.isFinite() || sample.exposure <= 0)) return false
        val first = samples.firstOrNull()
        if (first != null) {
            if (sample.epoch != first.epoch || sample.camera != first.camera || first.wb != sample.wb ||
                sample.time <= samples.last().time || (first.exposure == null) != (sample.exposure == null)) return false
            if (first.exposure != null && sample.exposure!!/first.exposure !in .5..2.0) return false
        }
        if (samples.size >= 16) return false
        samples.add(sample)
        return true
    }
    fun best(intent: LightIntent): Int? {
        if (samples.size < 2) return null
        val reference = samples.first().exposure
        return samples.indices.minByOrNull { i ->
            val sample = samples[i]
            val scale = if (reference == null) 1.0 else sqrt(reference/sample.exposure!!)
            val a = sample.image
            a.copy(center=(a.center*scale).coerceIn(0.0,1.0),background=(a.background*scale).coerceIn(0.0,1.0),
                side=a.side*scale).penalty(intent)
        }
    }

    /** Only previously observed views from this tracking session. Color reflects processed image evidence. */
    fun spatialMarks(epoch:String,intent:LightIntent):List<SpatialLightMark> {
        if(epoch.isEmpty()) return emptyList()
        val preferred=best(intent)
        return samples.mapIndexedNotNull { index,sample ->
            val pose=sample.pose?.takeIf { sample.epoch==epoch } ?: return@mapIndexedNotNull null
            SpatialLightMark(pose,index+1,index==preferred,sample.image.highlights>.17,sample.image.shadows>.45,sample.epoch)
        }
    }
}

internal class SmartCapture {
    private var since: Long? = null
    private var last = Long.MIN_VALUE
    var armed = false
        private set
    fun arm(enabled: Boolean) { armed = enabled; since = null; last = Long.MIN_VALUE }
    fun update(time: Long, eligible: Boolean): Boolean {
        if (!armed) return false
        if (!eligible || time <= last || last != Long.MIN_VALUE && time-last>450) since = null
        last = time
        if (!eligible) return false
        val start = since ?: time.also { since = it }
        if (time-start<900) return false
        arm(false)
        return true
    }
}

internal fun thermalInterval(status: Int) = when {
    status >= 4 -> Long.MAX_VALUE
    status >= 2 -> 650L
    else -> 180L
}

internal fun primaryCue(vararg messages: String?) = messages.firstOrNull { !it.isNullOrBlank() }
