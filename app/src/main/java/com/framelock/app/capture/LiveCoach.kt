package com.framelock.app.capture

import androidx.core.graphics.get
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import com.framelock.app.ui.*
import kotlinx.coroutines.*

import androidx.compose.ui.draw.clipToBounds
import android.view.TextureView
import android.speech.tts.TextToSpeech
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.framework.image.BitmapImageBuilder
import kotlin.math.abs

private fun lensHint(cameras:List<LensInfo>,look:Look,dark:Boolean):String {
    val lenses=cameras.filter { it.rear && (it.equivalent ?: 0.0)>0 }
    val main=lenses.minByOrNull { abs(it.equivalent!!-26) } ?: return "Lens data unavailable"
    val target=when {
        dark -> 26
        look.full || look==Look.PAIR -> 24
        else -> 70
    }
    val pick=lenses.minBy { abs(it.equivalent!!-target) }
    return "Try rear "+("%.1f×".format(pick.equivalent!!/main.equivalent!!))+" · camera "+pick.id+
        if(dark) " · low light" else " · "+pick.equivalent.toInt()+" mm equiv."
}

@Composable
internal fun BoxScope.LiveCoach(view:TextureView,config:Coaching,steps:List<Float>,ratio:Float,stable:()->Boolean?,capture:()->Unit) {
    var reading by remember(config) { mutableStateOf(Reading("Starting coach…",0,false)) }
    var limited by remember(config) { mutableStateOf(false) }
    var hint by remember(config) { mutableStateOf("") }
    var bodies by remember(config) { mutableStateOf(listOf<Map<Int,Joint>>()) }
    var speech by remember { mutableStateOf<TextToSpeech?>(null) }
    var enabled by remember { mutableStateOf(false) }
    DisposableEffect(config.voice) {
        enabled=false
        val engine=if(config.voice) TextToSpeech(view.context.applicationContext) { enabled=it==TextToSpeech.SUCCESS } else null
        speech=engine
        onDispose { engine?.stop(); engine?.shutdown() }
    }
    LaunchedEffect(view,config) {
        val context=view.context.applicationContext
        val look=config.look
        try {
            withContext(Dispatchers.Default) {
                val lenses=runCatching { DeviceCapabilityEngine.discover(context).cameras }.getOrDefault(emptyList())
                val model=if(look==Look.PRODUCT) null else try { PoseLandmarker.createFromOptions(context,
                    PoseLandmarker.PoseLandmarkerOptions.builder().setNumPoses(2)
                        .setBaseOptions(BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").build()).build()) } catch(e:LinkageError) { null } catch(e:RuntimeException) { null }
                val fallback=model==null && look!=Look.PRODUCT
                try {
                    var last=-1L
                    var spoken=""
                    var spokeAt=0L
                    var since=0L
                    var previous=0L
                    while(isActive) {
                        val heat=DeviceCapabilityEngine.thermal(context)
                        if(heat>=2) {
                            withContext(Dispatchers.Main) { reading=Reading("Cooling down · coach paused",0,false); bodies=emptyList();hint="" }
                            since=0; delay(2000);continue
                        }
                        val start=System.nanoTime()
                        val bitmap=withContext(Dispatchers.Main) {
                            val time=view.surfaceTexture?.timestamp
                            if(time==null || time==last || view.width<8 || view.height<8) null else {
                                last=time
                                val scale=384f/maxOf(view.width,view.height)
                                view.getBitmap((view.width*scale).toInt() and -2,(view.height*scale).toInt())
                            }
                        }
                        if(bitmap==null) { delay(120); continue }
                        try {
                            val points=if(model==null) emptyList() else BitmapImageBuilder(bitmap).build().use { image ->
                                model.detect(image).landmarks().map { pose ->
                                    pose.mapIndexedNotNull { i,j ->
                                        if(j.visibility().orElse(0f)>.55f && j.presence().orElse(0f)>.5f)
                                            i to Joint(j.x(),j.y(),j.z()) else null
                                    }.toMap()
                                }
                            }
                            val faceCue=if(fallback) framingCueFor(platformBoxes(bitmap)) else null
                            var edges=0; var border=0; var sum=0f; var count=0
                            for(y in 0 until bitmap.height step 5) {
                                var prev=-1
                                for(x in 0 until bitmap.width step 5) {
                                    val v=(bitmap[x,y] shr 8) and 255
                                    if(prev>=0 && (x<bitmap.width/6 || x>bitmap.width*5/6)) {
                                        border++; if(abs(v-prev)>45) edges++
                                    }
                                    prev=v; sum+=v; count++
                                }
                            }
                            val light=sum/count/255
                            withContext(Dispatchers.Main) {
                                val now=System.nanoTime()
                                val result=if(faceCue!=null) Reading(faceCue,0,false)
                                    else evaluate(look,points,light,edges>border*.25,stable())
                                bodies=points; reading=result
                                if(fallback) limited=true
                                hint=when {
                                    light<.32f && 1f in steps -> "Try 1× for low light"
                                    look==Look.PAIR && .5f in steps -> "Try 0.5× if space is tight"
                                    !look.full && look!=Look.PAIR && 3f in steps && light>.42f ->
                                        "Try 3× with room to step back · may crop"
                                    else -> lensHint(lenses,look,light<.32f)
                                }
                                if(enabled && config.voice && spoken!=result.cue && now-spokeAt>3500000000L) {
                                    speech?.speak(result.cue,TextToSpeech.QUEUE_FLUSH,null,"coach")
                                    spoken=result.cue; spokeAt=now
                                }
                                if(!result.ready || now-start>500000000L || now-previous>750000000L) since=0L
                                else if(since==0L) since=now
                                else if(config.auto && now-since>=1500000000L) { since=0; capture() }
                                previous=now
                            }
                        } finally { bitmap.recycle() }
                        delay(if(heat==1) 400L else 180L)
                    }
                } finally { model?.close() }
            }
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) { reading=Reading("Coach unavailable · use manual shutter",0,false);bodies=emptyList() }
        catch(e:LinkageError) { reading=Reading("Pose model unavailable",0,false) }
    }
    Canvas(Modifier.align(Alignment.Center).aspectRatio(ratio).clipToBounds()) {
        if(!limited && config.look!=Look.PRODUCT && !reading.ready) poseArt(config.look,Paper.copy(.45f),true)
        fun Joint.pos()=Offset(x*size.width,y*size.height)
        for(body in bodies) {
            for((a,b) in listOf(11 to 12,11 to 13,13 to 15,12 to 14,14 to 16,11 to 23,12 to 24,23 to 24,23 to 25,25 to 27,24 to 26,26 to 28)) {
                val from=body[a] ?: continue
                val to=body[b] ?: continue
                drawLine(Lime,from.pos(),to.pos(),2.dp.toPx())
                drawCircle(Paper,3.dp.toPx(),to.pos())
            }
        }
    }
    val progress by androidx.compose.animation.core.animateFloatAsState(reading.score/100f,label="Shot score")
    Row(Modifier.align(Alignment.BottomCenter).padding(10.dp).glass(23.dp,true).padding(14.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        if(!limited) Box(Modifier.size(52.dp),contentAlignment=Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(3.dp)) {
                val stroke=androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(),cap=androidx.compose.ui.graphics.StrokeCap.Round)
                drawCircle(Paper.copy(.18f),style=stroke)
                drawArc(Lime,-90f,progress*360f,false,style=stroke)
            }
            Body(reading.score.toString(),Paper)
        }
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
            Label(if(limited) "Face only · pose & auto off" else config.look.title+if(config.auto) "   •   AUTO ON" else "",Lime)
            Body(reading.cue,Paper)
            if(hint.isNotEmpty()) Body(hint)
        }
        CueArrow(reading.cue)
    }
}
