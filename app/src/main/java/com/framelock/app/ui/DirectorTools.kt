package com.framelock.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Dialog
import com.framelock.app.vision.*
import kotlin.math.*

internal enum class Composition(val tip: String) {
    NONE(""), THIRDS("Tap your subject to check thirds"), CENTER("Tap your subject to check centering"),
    SYMMETRY("Balance both sides of the axis"), GOLDEN_RATIO("Tap a point to check golden divisions"),
    SPIRAL("Place the focal point inside the curl"), LEADING_LINES("Look for lines pointing to your subject"),
    NEGATIVE_SPACE("Leave space ahead of the subject"), DIAGONAL("Follow a diagonal"),
    FRAME("Use a doorway or window"), LAYERS("Include foreground, subject and background")
}

internal fun pointAdvice(style: Composition, x: Float, y: Float): String? {
    if (x !in 0f..1f || y !in 0f..1f) return null
    val part = when (style) {
        Composition.CENTER -> .5f
        Composition.GOLDEN_RATIO -> .382f
        Composition.THIRDS -> 1f/3
        else -> return null
    }
    val dx = (if (x < .5f) part else 1-part)-x
    val dy = (if (y < .5f) part else 1-part)-y
    return when {
        hypot(dx,dy) < .05f -> "Marked point is near the guide"
        abs(dx) > abs(dy) -> if (dx>0) "Frame the marked point farther right" else "Frame the marked point farther left"
        else -> if (dy>0) "Frame the marked point lower" else "Frame the marked point higher"
    }
}

@Composable
internal fun GuideOverlay(style: Composition, pose: Boolean, roll: Float?, modifier: Modifier) {
    var point by remember(style) { mutableStateOf<Offset?>(null) }
    val interactive = pointAdvice(style,.5f,.5f)!=null
    LaunchedEffect(point) {
        kotlinx.coroutines.delay(2000)
        point = null
    }
    Canvas(if (!interactive) modifier else modifier.pointerInput(style) {
        detectTapGestures { point = Offset(it.x/size.width,it.y/size.height) }
    }) {
        val w = size.width
        val h = size.height
        fun p(x: Float,y: Float) = Offset(x*w,y*h)
        fun line(x: Float,y: Float,u: Float,v: Float) = drawLine(Color.White.copy(.65f),p(x,y),p(u,v),2f)
        when(style) {
            Composition.THIRDS,Composition.GOLDEN_RATIO -> {
                val part = if (style==Composition.THIRDS) 1f/3 else .382f
                for (t in listOf(part,1-part)) { line(t,0f,t,1f); line(0f,t,1f,t) }
            }
            Composition.CENTER -> drawCircle(Lime,w*.09f,center,style=Stroke(3f))
            Composition.SYMMETRY -> line(.5f,0f,.5f,1f)
            Composition.SPIRAL -> {
                var last = center
                for (i in 0..160) {
                    val angle = i*.075
                    val r = w*.47f*exp((angle-12)*.306).toFloat()
                    val next = center+Offset(cos(angle).toFloat()*r,sin(angle).toFloat()*r)
                    drawLine(Lime,last,next,2f)
                    last = next
                }
            }
            Composition.LEADING_LINES -> { line(0f,1f,.5f,.42f); line(1f,1f,.5f,.42f) }
            Composition.NEGATIVE_SPACE -> line(.33f,0f,.33f,1f)
            Composition.DIAGONAL -> line(0f,1f,1f,0f)
            Composition.FRAME -> drawRect(Lime,p(.12f,.12f),androidx.compose.ui.geometry.Size(w*.76f,h*.76f),style=Stroke(3f))
            Composition.LAYERS -> { line(0f,.35f,1f,.35f); line(0f,.72f,1f,.72f) }
            Composition.NONE -> Unit
        }
        point?.let { drawCircle(Lime,12f,p(it.x,it.y)) }
        if (pose) {
            drawCircle(Lime,w*.105f,p(.5f,.32f),style=Stroke(4f))
            line(.23f,.48f,.74f,.44f)
            line(.23f,.48f,.18f,.74f)
            line(.74f,.44f,.81f,.68f)
            line(.81f,.68f,.53f,.59f)
            line(.28f,.48f,.36f,.82f)
            line(.68f,.45f,.65f,.82f)
        }
        if (roll != null) {
            val axis = Offset(cos(roll)*w*.28f,sin(roll)*w*.28f)
            drawLine(if (abs(roll)<.035f) Lime else Coral,center-axis,center+axis,4f)
        }
    }
    point?.let { mark ->
        Box(Modifier.padding(top=100.dp).glass().padding(10.dp)) {
            Body(pointAdvice(style,mark.x,mark.y).orEmpty(),Paper)
        }
    }
}

@Composable
internal fun ScoutDialog(epoch: String, camera: String?, close: () -> Unit,
                         history: LightScout? = null, currentTimestamp: () -> Long? = { null },
                         onMarks: (List<SpatialLightMark>) -> Unit = {}, use: (Observation?) -> Unit) {
    val scout = history ?: remember(epoch,camera) { LightScout() }
    var intent by remember { mutableStateOf(LightIntent.SOFT) }
    var count by remember(epoch,camera,scout) { mutableIntStateOf(scout.samples.size) }
    var message by remember { mutableStateOf("Center the same subject each time. Explore a different angle between samples.") }
    val sample by VisualAnalysisRuntime.observation.collectAsState()
    val best = remember(count,intent,scout) { scout.best(intent) }
    LaunchedEffect(count,intent,epoch,scout) { onMarks(scout.spatialMarks(epoch,intent)) }
    Dialog(close) {
        val window = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        SideEffect {
            window?.setGravity(android.view.Gravity.BOTTOM)
            window?.setDimAmount(0f)
        }
        Column(Modifier.heightIn(max=352.dp).verticalScroll(rememberScrollState())) {
            Pane("LightScout · $count views") {
                Action(intent.title,Glyph.Next,false) { intent = LightIntent.entries[(intent.ordinal+1)%LightIntent.entries.size] }
                Body(message,Paper)
                Body("Processed center brightness. Moving the phone changes the view. Reposition the subject to change how light falls.")
                val current = sample?.takeIf { it.epoch==epoch && it.camera==camera && (epoch.isEmpty() || it.pose!=null) }
                current?.let { Body("Center ${(it.image.center*100).roundToInt()}% · clipped highlights ${(it.image.highlights*100).roundToInt()}%") }
                current?.image?.leftMinusRight?.takeIf { abs(it)>.08 }?.let {
                    Body(if(it>0) "The left side of the sampled image is brighter." else "The right side of the sampled image is brighter.")
                }
                if(current?.lightingGrid?.isNotEmpty()==true) {
                    Body("Sampled image regions · amber highlights · blue deep shadows")
                    Canvas(Modifier.fillMaxWidth().height(65.dp)) {
                        val cellW=size.width/6; val cellH=size.height/6
                        for(patch in current.lightingGrid) {
                            val color=when { patch.highlight -> Coral; patch.shadow -> Color(0xff4d8eec); else -> Paper.copy(alpha=.12f) }
                            drawRect(color,Offset(patch.center.x*size.width-cellW/2,patch.center.y*size.height-cellH/2),
                                androidx.compose.ui.geometry.Size(cellW-1,cellH-1))
                        }
                    }
                }
                if (best != null) Label("Best observed · View ${best+1}",Lime)
                Action("Sample this view",Glyph.Mark,enabled=current!=null && count<16) {
                    val value = current ?: return@Action
                    val timestamp=currentTimestamp()
                    val freshSpatial=epoch.isEmpty() || (timestamp!=null && value.captureTimestampNs?.let { timestamp-it in 0..850_000_000L }==true)
                    message = if (!freshSpatial || System.nanoTime()-value.time !in 0..850_000_000L || !scout.add(value))
                        "Wait for fresh, comparable exposure and tracking."
                    else {
                        count = scout.samples.size
                        "View $count saved. Keep the same subject centered."
                    }
                }
                if (best != null) {
                    val choice = scout.samples[best]
                    if (choice.pose != null) {
                        Body("Observed positions · lime is recommended · amber marks clipped highlights or deep shadows. Strokes show viewing direction.")
                        val poses = scout.samples.mapNotNull { it.pose }
                        Canvas(Modifier.fillMaxWidth().height(92.dp)) {
                            val minX = poses.minOf { it.x }
                            val minZ = poses.minOf { it.z }
                            val spanX = poses.maxOf { it.x } - minX
                            val spanZ = poses.maxOf { it.z } - minZ
                            val scale = min(size.width/max(.1,spanX),size.height/max(.1,spanZ))*.68
                            for (i in poses.indices.sortedBy { it==best }) {
                                val pose = poses[i]
                                val at = center + Offset(((pose.x-minX-spanX/2)*scale).toFloat(),((pose.z-minZ-spanZ/2)*scale).toFloat())
                                val sampleImage=scout.samples[i].image
                                val color = if (i==best) Lime else if(sampleImage.highlights>.17 || sampleImage.shadows>.45) Coral else Paper
                                drawCircle(color,4.dp.toPx(),at)
                                drawLine(color,at,at+Offset(sin(pose.yaw).toFloat(),-cos(pose.yaw).toFloat())*12.dp.toPx(),2.dp.toPx())
                            }
                        }
                    }
                    Body(if (choice.exposure==null) "Appearance only · exposure metadata unavailable" else "Approximate exposure normalization · white balance can vary")
                    val matched = current?.let { abs(it.image.penalty(intent)-choice.image.penalty(intent))<.08 }
                    if (matched == true) Body("Current appearance is close to the selected view.")
                    Action(if (choice.pose!=null) "Guide me back" else "Use as visual reference") {
                        use(choice)
                        close()
                    }
                }
                Action("Close",primary=false,onClick=close)
            }
        }
    }
}
