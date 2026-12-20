package com.framelock.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.framelock.app.vision.*
import kotlinx.coroutines.delay
import kotlin.math.*

internal enum class Tool { OFF, HISTOGRAM, ZEBRA, DETAIL, LIGHT, SAFE }

@Composable
internal fun LiveDrawing(g:Guide,camera:String,analysis:Boolean,tool:Tool,roll:Float?,rotation:Float?,steady:Boolean?,scouting:Boolean,
                         subjectGeometryGuide:Boolean=false,subjectGeometryAligned:Boolean?=null) {
    val latest by VisualAnalysisRuntime.scopes.collectAsState()
    val sample=latest?.takeIf { analysis && it.camera==camera }
    var fresh by remember(camera) { mutableStateOf<Scope?>(null) }
    val patch=remember(g,camera) { Patch() }
    var manual by remember(g,camera) { mutableStateOf(false) }
    var subject by remember(g,camera) { mutableStateOf<Mark?>(null) }
    var good by remember(g,camera) { mutableStateOf(false) }
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(g) {
        if(g.shape in listOf(Shape.MOVE,Shape.ROTATE,Shape.DEMO)) while(true) {
            phase=(phase+.025f)%1f
            delay(50)
        }
    }
    LaunchedEffect(sample,g,manual) {
        val age=sample?.let { (System.nanoTime()-it.time)/1000000 } ?: 999L
        fresh=sample?.takeIf { age in 0..650 }
        val p=fresh?.let { if(manual) patch.follow(it.image) else if(g.shape in listOf(Shape.PORTRAIT,Shape.FACE,Shape.BODY,Shape.SHOULDER,Shape.PAIR)) it.face else null }
        val old=subject
        subject=if(p!=null && old!=null && hypot(p.x-old.x,p.y-old.y)<.12f) Mark(.4f*old.x+.6f*p.x,.4f*old.y+.6f*p.y) else p
        good=alignment(subject?.let { hypot(it.x-g.target.x,it.y-g.target.y) },good)==Alignment.MATCH
        if(fresh!=null) delay(650-age)
        fresh=null
        subject=null
        good=false
    }
    val measured=when(g.shape) {
        Shape.LEVEL,Shape.LANDSCAPE,Shape.BUILDING,Shape.DUTCH -> alignment(roll?.let { abs(it-if(g.shape==Shape.DUTCH) .26f else 0f) })
        Shape.ROTATE -> alignment(rotation?.let { abs(it-PI.toFloat()/4) })
        Shape.HOLD -> if(steady==null) Alignment.UNKNOWN else if(steady) Alignment.MATCH else Alignment.ADJUST
        else -> if(subjectGeometryGuide && !manual) when(subjectGeometryAligned) {
            true -> Alignment.MATCH; false -> Alignment.ADJUST; null -> Alignment.UNKNOWN
        } else if(subject==null) Alignment.UNKNOWN else if(good) Alignment.MATCH else Alignment.ADJUST
    }
    val state=if(g.shape==Shape.ROTATE && g.motion=="tilt") readiness(listOf(measured,alignment(roll?.let { abs(it) })))
        else captureReadiness(g.shape,measured,fresh,steady)
    val amber=Color(0xffffba52)
    val ink=when(state){Alignment.MATCH->Lime; Alignment.ADJUST->amber; else->Color.LightGray}
    val white=Color.White.copy(.82f)
    val kind=when(g.shape){
        Shape.PRODUCT->if(subject==null) "Tap product" else "Frame · AF · light · hold"
        Shape.HOLD->"Stability"
        Shape.DUTCH,Shape.LEVEL,Shape.LANDSCAPE,Shape.BUILDING->"Roll"
        Shape.ROTATE->if(rotation==null) "Rotation example" else "Gyro turn"
        Shape.MOVE,Shape.DEMO->if(subject!=null) "Texture · 2D" else "Example · 2D"
        else->if(manual) "Texture" else if(subjectGeometryGuide) "Subject framing" else if(fresh==null) "Guide only" else if(subject!=null) "Face center" else "Tap detail"
    }
    Canvas(Modifier.fillMaxSize().pointerInput(patch) {
        detectTapGestures(onLongPress={ manual=false;subject=null },onTap={ tap ->
            val p=Mark(tap.x/size.width,tap.y/size.height)
            val image=fresh?.image
            subject=null
            manual=image!=null && patch.select(image,p)
            if(manual) subject=p
        })
    }) {
        val w=size.width
        val h=size.height
        val stroke=1.6.dp.toPx()
        fun at(x:Float,y:Float)=Offset(w*x,h*y)
        fun line(a:Float,b:Float,c:Float,d:Float,color:Color=white)=drawLine(color,at(a,b),at(c,d),stroke)
        fun box(x:Float,y:Float,a:Float,b:Float,color:Color=white)=drawRect(color,at(x,y),Size(w*a,h*b),style=Stroke(stroke))
        fun portrait(x:Float,y:Float,r:Float) {
            drawOval(white,at(x-r,y-r*w/h*1.3f),Size(2*r*w,2.6f*r*w),style=Stroke(stroke))
            line(x-r,y-.01f,x+r,y-.01f)
            val base=y+r*w/h*1.45f
            line(x-r*.55f,base,x-r*1.85f,base+.055f)
            line(x+r*.55f,base,x+r*1.85f,base+.055f)
            line(x-r*1.85f,base+.055f,x-r*2,base+.15f)
            line(x+r*1.85f,base+.055f,x+r*2,base+.15f)
        }
        val toolNow=if(scouting) Tool.LIGHT else tool
        fresh?.let { data ->
            val im=data.image
            if(toolNow==Tool.HISTOGRAM) {
                val scale=.14f*h/data.histogram.max().coerceAtLeast(1)
                data.histogram.forEachIndexed { i,n -> drawRect(white,Offset(w*(.05f+i*.012f),.91f-n*scale),Size(.01f*w,n*scale)) }
            }
            if(toolNow in listOf(Tool.ZEBRA,Tool.LIGHT,Tool.DETAIL)) {
                val dx=w/im.width
                val dy=h/im.height
                im.pixels.forEachIndexed { i,b ->
                    val v=b.toInt() and 255
                    val x=i%im.width
                    val y=i/im.width
                    val color=when {
                        toolNow==Tool.DETAIL -> if(x>0 && abs(v-(im.pixels[i-1].toInt() and 255))>52) Lime else null
                        v>=240 && (x+y)%5<2 -> amber
                        v<=15 && toolNow==Tool.LIGHT -> Color.Cyan.copy(.35f)
                        else->null
                    }
                    if(color!=null) drawRect(color,Offset(dx*x,dy*y),Size(dx,dy))
                }
            }
        }
        if(g.motion=="square_portrait" || g.motion=="photo_4_3" || g.motion=="vertical_safe_zones") {
            val ratio=when(g.motion) { "photo_4_3"->.75f; "square_portrait"->1f; else->9f/16 }
            val fw=min(1f,h*ratio/w)
            val fh=min(1f,w/ratio/h)
            box((1-fw)/2,(1-fh)/2,fw,fh)
        }
        if(toolNow==Tool.SAFE) box(.07f,.1f,.86f,.8f)
        if(scouting) { box(.3f,.3f,.4f,.4f);return@Canvas }
        when(g.shape) {
            Shape.FACE,Shape.PORTRAIT,Shape.BODY -> {
                if(!subjectGeometryGuide) {
                val r=when(g.shape){Shape.FACE->.245f;Shape.BODY->.085f;else->.165f}
                portrait(g.target.x,g.target.y,r)
                line(.3f,.09f,.7f,.09f)
                if(g.shape==Shape.BODY) {
                    line(.36f,.44f,.4f,.62f); line(.64f,.44f,.6f,.62f)
                    for(s in listOf(-1,1)) line(.5f+s*.1f,.62f,.5f+s*.13f,.92f)
                }
                }
            }
            Shape.PAIR->{ portrait(.33f,.35f,.11f);portrait(.67f,.35f,.11f) }
            Shape.SHOULDER->{ portrait(.66f,.35f,.14f);portrait(.04f,.39f,.28f) }
            Shape.PRODUCT->{ box(.21f,.24f,.58f,.52f);line(.5f,.12f,.5f,.88f);box(.45f,.46f,.1f,.08f) }
            Shape.BUILDING->{for(x in listOf(.18f,.5f,.82f)) line(x,.1f,x,.9f);for(y in listOf(.3f,.7f)) line(.08f,y,.92f,y) }
            Shape.MOVE,Shape.DEMO->{
                val t=if(g.motion in listOf("pull_out","dolly_out")) 1-phase else phase
                when(g.motion) {
                    "arc","orbit","drone_orbit" -> {
                        drawOval(white,at(.12f,.57f),Size(w*.76f,h*.21f),style=Stroke(stroke))
                        drawCircle(white,5.dp.toPx(),at(.5f+.38f*cos(t*6.28f),.675f+.105f*sin(t*6.28f)))
                    }
                    "tracking","truck"->{line(.15f,.68f,.85f,.68f);box(.1f+t*.7f,.64f,.1f,.08f)}
                    "pedestal"->{line(.68f,.8f,.68f,.2f);box(.63f,.76f-t*.6f,.1f,.08f)}
                    else->{for(s in listOf(-1,1)) line(.5f+s*.4f,.91f,.5f+s*.09f,.52f)
                        val r=.32f-.24f*t
                        box(.5f-r,.71f-.24f*t,2*r,r*.6f)}
                }
            }
            Shape.ROTATE->{
                val vertical=g.motion=="tilt"
                fun pt(t:Float)=if(vertical) at(.46f+.1f*sin(PI.toFloat()*t),.82f-.64f*t) else at(.18f+.64f*t,.54f-.1f*sin(PI.toFloat()*t))
                for(i in 1..24) drawLine(white,pt((i-1)/24f),pt(i/24f),stroke)
                drawCircle(white,8.dp.toPx(),pt(1f),style=Stroke(stroke))
                drawCircle(ink,5.dp.toPx(),pt(rotation?.let { (it/.7854f).coerceIn(0f,1f) } ?: phase))
            }
            Shape.GRID->if(g.motion=="vertical_safe_zones") box(.1f,.12f,.8f,.76f)
            else->Unit
        }
        if(g.shape in listOf(Shape.LEVEL,Shape.LANDSCAPE,Shape.BUILDING,Shape.DUTCH)) {
            val target=if(g.shape==Shape.DUTCH) .26f else 0f
            line(.15f,.5f-.35f*w/h*tan(target),.85f,.5f+.35f*w/h*tan(target))
            roll?.let { val d=Offset(cos(it),sin(it))*w*.29f;drawLine(ink,center-d,center+d,stroke*2) }
        }
        val goal=at(g.target.x,g.target.y)
        if(!subjectGeometryGuide || manual) drawCircle(ink,11.dp.toPx(),goal,style=Stroke(stroke))
        subject?.takeIf { !subjectGeometryGuide || manual }?.let {
            val current=at(it.x,it.y)
            drawLine(ink,current,goal,stroke)
            box(it.x-.055f,it.y-.045f,.11f,.09f,ink)
        }
        if(state==Alignment.MATCH) {
            drawLine(ink,goal+Offset(-14f,0f),goal+Offset(-3f,10f),stroke)
            drawLine(ink,goal+Offset(-3f,10f),goal+Offset(17f,-12f),stroke)
        }
    }
    if(!scouting) Box(Modifier.padding(8.dp).glass().padding(7.dp)) {
        Label(kind+when(state){Alignment.MATCH->" ✓";Alignment.ADJUST->" ◇";else->" · —"},ink,10)
    }
}
