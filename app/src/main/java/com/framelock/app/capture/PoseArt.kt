package com.framelock.app.capture

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import com.framelock.app.ui.*
import kotlinx.coroutines.*

import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

internal fun DrawScope.poseArt(look:Look,tint:Color,guide:Boolean=false) {
    val unit=minOf(size.width,size.height)
    val weight=if(guide) 2.dp.toPx() else unit*.065f
    fun pt(x:Float,y:Float)=Offset(size.width*x,size.height*y)
    fun line(a:Offset,b:Offset)=drawLine(tint,a,b,weight,StrokeCap.Round)
    if(look==Look.PRODUCT) {
        val a=pt(.18f,.32f);val b=pt(.5f,.49f);val c=pt(.82f,.32f)
        line(a,b);line(b,c);line(a,pt(.5f,.15f));line(c,pt(.5f,.15f))
        line(a,pt(.18f,.7f));line(c,pt(.82f,.7f));line(b,pt(.5f,.87f))
        line(pt(.18f,.7f),pt(.5f,.87f));line(pt(.82f,.7f),pt(.5f,.87f))
        return
    }
    fun person(x:Float,side:Float=1f) {
        val s=if(look==Look.PAIR) .64f else 1f
        val turn=when(look) { Look.STREET,Look.SOCIAL -> .07f; Look.ACTION -> .14f; Look.PAIR -> .06f*side;else -> 0f }
        val spread=when(look) { Look.ACTION -> .32f; Look.STREET -> .21f; Look.SOCIAL -> .15f;else -> .09f }
        val half=(if(look==Look.CINEMA) .11f else .16f)*s
        val top=if(guide && !look.full) .26f else .15f
        val shoulder=if(guide && !look.full) .47f else .32f
        val hip=if(guide && !look.full) .95f else .6f
        val head=pt(x+turn,top)
        drawCircle(tint,unit*.092f*s,head,style=Stroke(weight))
        val left=pt(x-half+turn,shoulder)
        val right=pt(x+half+turn,shoulder+if(look==Look.CINEMA) .055f else 0f)
        val mid=pt(x,hip)
        line(left,right);line((left+right)*.5f,mid)
        for(d in listOf(-1f,1f)) {
            val start=if(d<0) left else right
            val elbow=pt(x+turn+d*.23f*s,(hip+shoulder)/2)
            line(start,elbow)
            line(elbow,when {
                look==Look.ACTION -> pt(x+d*.38f,.24f)
                look==Look.SOCIAL && d>0 -> mid
                look==Look.CINEMA && d<0 -> pt(x-.12f,.23f)
                else -> pt(x+d*.19f*s,hip+.055f)
            })
            line(mid,pt(x+d*spread*s,if(guide && !look.full) 1.5f else .91f))
        }
    }
    if(look==Look.PAIR) { person(.32f);person(.68f,-1f) } else person(if(guide) look.target else .5f)
}

@Composable
internal fun CueArrow(cue:String) {
    val direction=when {
        cue.contains("Move left") -> -1
        cue.contains("Move right") -> 1
        else -> return
    }
    val animation=androidx.compose.animation.core.rememberInfiniteTransition(label="Direction")
    val offset by animation.animateFloat(0f,1f,infiniteRepeatable(tween(550),RepeatMode.Reverse),label="Nudge")
    Canvas(Modifier.size(34.dp)) {
        val tip=center+Offset(direction*size.width*(.22f+offset*.12f),0f)
        for(d in listOf(-1,1)) drawLine(Lime,tip,tip+Offset(-direction*size.width*.3f,d*size.height*.26f),3.dp.toPx(),StrokeCap.Round)
        drawLine(Lime,tip,tip-Offset(direction*size.width*.6f,0f),3.dp.toPx(),StrokeCap.Round)
    }
}
