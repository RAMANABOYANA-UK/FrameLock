package com.framelock.app.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val Orchid = Color(0xFFBCA6FF)
private val Sky = Color(0xFF86C1FF)

@Composable
internal fun Welcome(history: () -> Unit, watch: () -> Unit, live: () -> Unit, explore: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    fun open(type: Class<*>) = context.startActivity(android.content.Intent(context, type))
    val pager = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF171932), Ink, Color(0xFF0C1824))))
        .safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 540.dp).fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Symbol(Glyph.Mark, 30.dp, Lime)
                Text("FrameLock", color = Paper, fontSize = 25.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = (-1).sp, modifier = Modifier.weight(1f))
                Row(Modifier.glass(26.dp).clickable(role = Role.Button) {
                    context.startActivity(com.framelock.app.capture.MediaReviewActivity.intent(context, null))
                }.heightIn(min = 48.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Symbol(Glyph.Gallery, 17.dp)
                    Text("Gallery", color = Paper, fontSize = 14.sp)
                }
            }
            Box(Modifier.fillMaxWidth().aspectRatio(1.36f).clip(RoundedCornerShape(30.dp))) {
                HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                    Box(Modifier.fillMaxSize()) {
                        Image(painterResource(still(page)), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                            0f to Ink.copy(.48f), .30f to Color.Transparent, .50f to Color.Transparent, 1f to Ink.copy(.97f))))
                        Column(Modifier.align(Alignment.BottomStart).padding(start = 19.dp, bottom = 22.dp, end = 75.dp)) {
                            Label("Shot 0${page + 1}  /  03", Lime)
                            Text(listOf("Two shot", "Over the shoulder", "Reverse shot")[page], color = Paper,
                                fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 29.sp, letterSpacing = (-.8).sp)
                        }
                    }
                }
                Row(Modifier.align(Alignment.TopStart).padding(12.dp).clip(CircleShape)
                    .background(Ink.copy(.76f)).clickable(role = Role.Button, onClick = watch)
                    .heightIn(min = 48.dp).padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Symbol(Glyph.Play, 15.dp, Lime)
                    Text("9s demo", color = Paper, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
                Row(Modifier.align(Alignment.TopEnd).padding(22.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(3) { index ->
                        val active = index == pager.currentPage
                        val length by animateDpAsState(if (active) 23.dp else 7.dp, label = "Shot selection")
                        Box(Modifier.width(length).height(5.dp).background(if (active) Lime else Paper.copy(.6f), CircleShape))
                    }
                }
                Box(Modifier.align(Alignment.BottomEnd).padding(14.dp)) {
                    RoundAction(Glyph.Next, "Next framing example") {
                        scope.launch { pager.animateScrollToPage((pager.currentPage + 1) % 3) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.horizontalGradient(
                listOf(Lime, Color(0xFF83DEFF)))).clickable(role = Role.Button) {
                    open(com.framelock.app.capture.CaptureActivity::class.java)
                }.padding(15.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(48.dp).background(Ink, CircleShape), contentAlignment = Alignment.Center) {
                    Symbol(Glyph.Camera, 25.dp, Lime)
                }
                Column(Modifier.weight(1f)) {
                    Text("Open camera", color = Ink, fontWeight = FontWeight.Bold, fontSize = 21.sp, letterSpacing = (-.6).sp)
                    Text("Photo, video & face guides", color = Ink.copy(.8f), fontSize = 13.sp)
                }
                Symbol(Glyph.Launch, 23.dp, Ink)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StartTile("Projects", "Edit & export", Glyph.Slate, Orchid, Modifier.weight(1f)) {
                    open(com.framelock.app.capture.FilmProjectActivity::class.java)
                }
                StartTile("Shot ideas", "Styles & tips", Glyph.Grid, Sky, Modifier.weight(1f)) {
                    open(com.framelock.app.CreativeActivity::class.java)
                }
            }
            Row(Modifier.fillMaxWidth().glass(22.dp, true).clickable(role = Role.Button, onClick = live)
                .padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                Symbol(Glyph.Mark, 29.dp, Lime)
                Column(Modifier.weight(1f)) {
                    Text("AR guide", fontWeight = FontWeight.SemiBold, color = Paper, fontSize = 18.sp)
                    Body("Practise camera placement")
                }
                Symbol(Glyph.Next, 18.dp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { Action("Shot planner", Glyph.Slate, false, onClick = explore) }
                Box(Modifier.weight(1f)) { Action("AR history", Glyph.Reviews, false, onClick = history) }
            }
        }
    }
}

@Composable
private fun StartTile(name: String, subtitle: String, icon: Glyph, tint: Color, modifier: Modifier, click: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Column(modifier.clip(shape).background(Brush.linearGradient(listOf(tint.copy(.25f), tint.copy(.06f))))
        .border(1.dp, tint.copy(.23f), shape).clickable(role = Role.Button, onClick = click).padding(17.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Symbol(icon, 27.dp, tint)
            Symbol(Glyph.Launch, 17.dp, tint)
        }
        Spacer(Modifier.height(12.dp))
        Text(name, color = Paper, fontWeight = FontWeight.Bold, fontSize = 19.sp, letterSpacing = (-.5).sp)
        Body(subtitle)
    }
}

@Composable
internal fun DirectCamera() {
    val context = androidx.compose.ui.platform.LocalContext.current
    Action("Open camera without AR", Glyph.Camera, false) {
        context.startActivity(android.content.Intent(context, com.framelock.app.capture.CaptureActivity::class.java))
    }
}
