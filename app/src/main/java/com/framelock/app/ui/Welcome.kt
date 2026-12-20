package com.framelock.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val CanvasWhite = Color(0xFFFAF9F6)
internal val Graphite = Color(0xFF141311)
internal val Orange = Color(0xFFFF9D1C)
internal val Outline = Color(0xFFE4E1DB)

@Composable
internal fun Welcome(
    history: () -> Unit, watch: () -> Unit, live: () -> Unit, explore: () -> Unit,
    availability: com.framelock.app.ar.ArAvailability, installInProgress: Boolean, installAr: () -> Unit
) {
    LightStatusBar()
    val context = androidx.compose.ui.platform.LocalContext.current
    fun open(type: Class<*>) = context.startActivity(android.content.Intent(context, type))
    Box(Modifier.fillMaxSize().background(CanvasWhite).safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxSize()) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("FrameLock", color = Graphite, fontSize = 28.sp, fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Serif, letterSpacing = (-1.2).sp)
                Box(Modifier.padding(start = 3.dp, top = 13.dp).size(7.dp).background(Orange, CircleShape))
                Spacer(Modifier.weight(1f))
                Box(Modifier.clip(CircleShape).background(Graphite).clickable(role=Role.Button) {
                    startLens(context,true)
                }.heightIn(min=48.dp).padding(horizontal=16.dp),contentAlignment=Alignment.Center) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                        Symbol(Glyph.Mark,18.dp,Orange)
                        Text("AI Coach",color=Color.White,fontSize=14.sp,fontWeight=FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFFFC56E), Orange)))
                .clickable(role = Role.Button) { open(com.framelock.app.capture.CaptureActivity::class.java) }) {
                Canvas(Modifier.align(Alignment.CenterEnd).fillMaxWidth(.33f).aspectRatio(1f)) {
                    val pivot = Offset(size.width * .77f, size.height * .51f)
                    val radius = size.width * .52f
                    drawCircle(Graphite, radius, pivot)
                    drawCircle(Orange, radius * .91f, pivot, style = Stroke(1.dp.toPx()))
                    repeat(48) { i ->
                        rotate(i * 7.5f, pivot) {
                            drawLine(Orange, pivot + Offset(0f, -radius * .85f),
                                pivot + Offset(0f, -radius * if (i % 4 == 0) .72f else .8f), 1.dp.toPx())
                        }
                    }
                    repeat(6) { i ->
                        rotate(i * 60f, pivot) {
                            drawLine(Orange, pivot + Offset(0f, -radius * .34f),
                                pivot + Offset(radius * .55f, -radius * .022f), 1.6.dp.toPx())
                        }
                    }
                }
                Column(Modifier.fillMaxWidth(.72f).padding(start = 20.dp, top = 18.dp, bottom = 18.dp)) {
                    Text("New shot", color = Graphite, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.3).sp)
                    Text("Photos & video", color = Graphite, fontSize = 14.sp, lineHeight = 20.sp)
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.background(Graphite, CircleShape).heightIn(min = 48.dp).padding(horizontal = 17.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Symbol(Glyph.Camera, 20.dp, Paper)
                        Text("Open camera", color = Paper, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Studio tools", color = Graphite, fontWeight = FontWeight.Bold, fontSize = 21.sp, letterSpacing = (-.6).sp)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ToolTile("Projects", "Edit & export", Glyph.Slate, Modifier.weight(1f)) {
                    open(com.framelock.app.capture.FilmProjectActivity::class.java)
                }
                ToolTile("Shot ideas", "Styles & tips", Glyph.Grid, Modifier.weight(1f)) {
                    open(com.framelock.app.CreativeActivity::class.java)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ToolTile("Shot planner", "Plan a scene", Glyph.Planner, Modifier.weight(1f), click = explore)
                ToolTile("AR guide", availability.reason, Glyph.Mark, Modifier.weight(1f),
                    enabled = availability.canOpen && !installInProgress, click = live)
            }
            if (availability.canInstall) {
                Spacer(Modifier.height(8.dp))
                ToolTile(if (installInProgress) "Waiting for AR services" else "Install / update AR services",
                    "Opens Google Play Services for AR", Glyph.Launch, Modifier.fillMaxWidth(),
                    enabled = !installInProgress, click = installAr)
            }
            Spacer(Modifier.height(18.dp))
            Column(Modifier.clip(RoundedCornerShape(22.dp)).background(Graphite)) {
                PracticeRow("Rehearse without AR", Glyph.Play, watch)
                Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(Color.White.copy(.16f)))
                PracticeRow("AR history", Glyph.Reviews, history)
            }
        }
        StudioDock(false)
        }
    }
}

@Composable
private fun ToolTile(name: String, subtitle: String, icon: Glyph, modifier: Modifier,
    enabled: Boolean = true, click: () -> Unit) {
    val shape = RoundedCornerShape(21.dp)
    Column(modifier.fillMaxHeight().clip(shape).background(Color.White).border(1.dp, Outline, shape)
        .clickable(enabled = enabled, role = Role.Button, onClick = click).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.size(36.dp).background(Color(0xFFFFE6C2), CircleShape), contentAlignment = Alignment.Center) {
                Symbol(icon, 20.dp, Graphite)
            }
            if (enabled) Symbol(Glyph.Launch, 16.dp, Graphite)
        }
        Spacer(Modifier.height(12.dp))
        Text(name, color = Graphite, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 21.sp, letterSpacing = (-.4).sp)
        Text(subtitle, color = Color(0xFF65615B), fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@Composable
private fun PracticeRow(name: String, icon: Glyph, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click)
        .heightIn(min = 50.dp).padding(horizontal = 19.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Symbol(icon, 20.dp, Orange)
        Text(name, color = Paper, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Symbol(Glyph.Next, 16.dp, Paper)
    }
}

@Composable
internal fun DirectCamera() {
    val context = androidx.compose.ui.platform.LocalContext.current
    Action("Open camera without AR", Glyph.Camera, false) {
        context.startActivity(android.content.Intent(context, com.framelock.app.capture.CaptureActivity::class.java))
    }
}

internal fun startLens(context:android.content.Context,coach:Boolean) {
    context.startActivity(android.content.Intent(context,com.framelock.app.capture.CaptureActivity::class.java)
        .putExtra("openCoach",coach).addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP))
}

@Composable
internal fun StudioDock(gallery:Boolean) {
    val context=androidx.compose.ui.platform.LocalContext.current
    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=6.dp)
        .background(Graphite,RoundedCornerShape(28.dp)).padding(6.dp)) {
        listOf(Glyph.Home to "Home",Glyph.Camera to "Camera",Glyph.Mark to "AI Coach",Glyph.Gallery to "Gallery").forEachIndexed { i,(icon,name) ->
            val selected=i==if(gallery) 3 else 0
            val tint=if(selected) Graphite else Color.White
            Column(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(if(selected) Orange else Color.Transparent)
                .clickable(enabled=!selected,role=Role.Tab) {
                    when(i) {
                        0 -> context.startActivity(android.content.Intent(context,com.framelock.app.StudioActivity::class.java)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP))
                        3 -> context.startActivity(com.framelock.app.capture.MediaReviewActivity.intent(context,null))
                        else -> startLens(context,i==2)
                    }
                }.padding(vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Symbol(icon,21.dp,tint)
                Spacer(Modifier.height(3.dp))
                Text(name,color=tint,fontSize=12.sp,fontWeight=FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun LightStatusBar() {
    val view=androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(view) {
        val activity=generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()
        val bars=activity?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it,view) }
        val original=bars?.isAppearanceLightStatusBars ?: false
        bars?.isAppearanceLightStatusBars=true
        onDispose { bars?.isAppearanceLightStatusBars=original }
    }
}
