package com.framelock.app.vision

import kotlin.math.*

internal enum class Shape { PORTRAIT, FACE, BODY, PAIR, SHOULDER, PRODUCT, LANDSCAPE, BUILDING, LEVEL, DUTCH, GRID, MOVE, ROTATE, DEMO, HOLD }
internal data class Mark(val x: Float,val y: Float)
internal data class Guide(val shape: Shape,val target: Mark=Mark(.5f,.5f),val style: String="NONE",val motion: String="")
internal fun guideFor(id: String): Guide = when(id) {
    "close_up","extreme_close_up","reaction","medium_close_up","headroom" -> Guide(Shape.FACE,Mark(.5f,.39f))
    "full","medium_wide","cowboy","environmental_portrait" -> Guide(Shape.BODY,Mark(.5f,.21f))
    "portrait","medium","profile","three_quarter","rear_view","single","clean_single","eye_level","square_portrait","silhouette" -> Guide(Shape.PORTRAIT,Mark(if(id=="profile") .33f else .5f,.34f),motion=id)
    "dialogue","master","two_shot","group","reverse" -> Guide(Shape.PAIR,Mark(.33f,.35f))
    "over_the_shoulder","dirty_single" -> Guide(Shape.SHOULDER,Mark(.66f,.35f))
    "architecture" -> Guide(Shape.BUILDING)
    "wide","extreme_wide","landscape","panorama","horizon" -> Guide(Shape.LANDSCAPE,style="THIRDS")
    "dutch" -> Guide(Shape.DUTCH)
    "low_angle","high_angle","birds_eye","ground_level","worm_eye","pov" -> Guide(Shape.LEVEL,motion=id)
    "macro","insert","product","food","rack_focus","cutaway" -> Guide(Shape.PRODUCT)
    "dolly","dolly_in","push_in","pull_out","dolly_out","tracking","truck","pedestal","arc","orbit" -> Guide(Shape.MOVE,motion=id)
    "tilt","pan","whip_pan" -> Guide(Shape.ROTATE,motion=id)
    "static","handheld","frame_memory" -> Guide(Shape.HOLD)
    "","thirds","golden_ratio","lead_room","negative_space" -> {
        val part=if(id=="golden_ratio") .382f else 1f/3
        Guide(Shape.GRID,Mark(part,part),when(id) {
            "" -> "THIRDS"
            "thirds","golden_ratio" -> id.uppercase()
            else -> "NEGATIVE_SPACE"
        })
    }
    "diagonal","layers","symmetry","leading_lines","centered","frame_within_frame" ->
        Guide(Shape.GRID,style=when(id) { "centered" -> "CENTER"; "frame_within_frame" -> "FRAME"; else -> id.uppercase() })
    "vertical_safe_zones","photo_4_3" -> Guide(Shape.GRID,motion=id)
    "dolly_zoom","drone_orbit","zoom","long_exposure","time_lapse","slow_motion" -> Guide(Shape.DEMO,motion=id)
    "center" -> Guide(Shape.GRID,style="CENTER")
    "frame" -> Guide(Shape.GRID,style="FRAME")
    "spiral" -> Guide(Shape.GRID,style="SPIRAL")
    else -> Guide(Shape.GRID,style="THIRDS",motion="fallback")
}

internal fun previewMark(x: Float,y: Float,source: Float,preview: Float,rotation: Int,mirror: Boolean): Mark {
    val u=.5f+(x-.5f)*max(1f,source/preview)
    val v=.5f+(y-.5f)*max(1f,preview/source)
    val p=when(rotation) {
        90 -> Mark(1-v,u)
        180 -> Mark(1-u,1-v)
        270 -> Mark(v,1-u)
        else -> Mark(u,v)
    }
    return if(mirror) p.copy(x=1-p.x) else p
}

internal data class Scope(val camera:String,val time:Long,val image:GrayAnalysisImage,val histogram:IntArray,val face:Mark?=null,val focus:Int?=null)
internal fun scope(id:String,time:Long,image:GrayAnalysisImage,ratio:Float,rotation:Int,mirror:Boolean,face:Mark?,focus:Int?=null):Scope {
    val source=image.width.toFloat()/image.height
    val w=if(rotation%180==0) 96 else 72
    val h=if(w==96) 72 else 96
    val bins=IntArray(32)
    val pixels=ByteArray(w*h) { i ->
        val x=(i%w+.5f)/w
        val y=(i/w+.5f)/h
        val a=if(mirror) 1-x else x
        val u=when(rotation){90->y;180->1-a;270->1-y;else->a}
        val v=when(rotation){90->1-a;180->1-y;270->a;else->y}
        val col=((.5f+(u-.5f)*min(1f,ratio/source))*image.width).toInt().coerceIn(0,image.width-1)
        val row=((.5f+(v-.5f)*min(1f,source/ratio))*image.height).toInt().coerceIn(0,image.height-1)
        image.pixels[row*image.width+col].also { bins[(it.toInt() and 255)/8]++ }
    }
    return Scope(id,time,GrayAnalysisImage(w,h,pixels),bins,face,focus)
}

internal enum class Alignment { UNKNOWN, ADJUST, MATCH }
internal fun alignment(error:Float?,wasGood:Boolean=false):Alignment = when {
    error==null || !error.isFinite() -> Alignment.UNKNOWN
    error <= (if(wasGood) .065f else .045f) -> Alignment.MATCH
    else -> Alignment.ADJUST
}
internal fun readiness(required:List<Alignment>) = when {
    required.isEmpty() || Alignment.UNKNOWN in required -> Alignment.UNKNOWN
    Alignment.ADJUST in required -> Alignment.ADJUST
    else -> Alignment.MATCH
}

// Track a user-selected texture, never infer a person's identity from it.
internal class Patch {
    private var template:IntArray?=null
    private var center:Mark?=null
    private fun pixel(im:GrayAnalysisImage,x:Int,y:Int)=im.pixels[y*im.width+x].toInt() and 255
    fun select(im:GrayAnalysisImage,p:Mark):Boolean {
        template=null
        center=null
        val x=(p.x*im.width).toInt()
        val y=(p.y*im.height).toInt()
        if(x !in 4 until im.width-4 || y !in 4 until im.height-4) return false
        val t=IntArray(81){pixel(im,x+it%9-4,y+it/9-4)}
        if(t.max()-t.min()<40) return false
        center=p
        template=t
        return true
    }
    fun follow(im:GrayAnalysisImage):Mark? {
        val c=center ?: return null
        val t=template ?: return null
        val x=(c.x*im.width).toInt()
        val y=(c.y*im.height).toInt()
        var best=Int.MAX_VALUE
        var next=Int.MAX_VALUE
        var result:Mark?=null
        for(j in max(4,y-7)..min(im.height-5,y+7)) for(i in max(4,x-7)..min(im.width-5,x+7)) {
            var cost=0
            for(k in t.indices) cost+=abs(t[k]-pixel(im,i+k%9-4,j+k/9-4))
            if(cost<best) {
                next=best
                best=cost
                result=Mark((i+.5f)/im.width,(j+.5f)/im.height)
            } else next=min(next,cost)
        }
        center=result?.takeIf { best<81*22 && next>best*1.08+30 }
        return center
    }
}



internal fun <T:Any> cleanOutputs(preview:T,video:T?,photo:T?,analysis:T?,recording:Boolean):List<T> =
    listOfNotNull(preview,if(recording) requireNotNull(video) else photo,analysis)


internal fun captureReadiness(shape:Shape,position:Alignment,scope:Scope?,steady:Boolean?):Alignment {
    if(shape!=Shape.PRODUCT) return position
    val focus=when(scope?.focus) {
        2,4 -> Alignment.MATCH
        5,6 -> Alignment.ADJUST
        else -> Alignment.UNKNOWN
    }
    val exposure=scope?.let {
        val clipped=it.histogram.last()+it.histogram.first()
        if(clipped<it.image.pixels.size*.12) Alignment.MATCH else Alignment.ADJUST
    } ?: Alignment.UNKNOWN
    val stability=when(steady) { true->Alignment.MATCH; false->Alignment.ADJUST; null->Alignment.UNKNOWN }
    return readiness(listOf(position,focus,exposure,stability))
}
