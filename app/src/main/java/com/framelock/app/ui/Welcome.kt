package com.framelock.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun Welcome(history: () -> Unit, watch: () -> Unit, live: () -> Unit, explore: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    fun open(type: Class<*>) = context.startActivity(android.content.Intent(context, type))
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(
        0f to Ink.copy(.55f), .32f to Color.Transparent, .45f to Ink.copy(.15f), .61f to Ink.copy(.97f), 1f to Ink
    )).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val room = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 490.dp).fillMaxWidth().padding(top = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Symbol(Glyph.Mark, 26.dp, Lime)
                Text("FrameLock", color = Paper, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = (-.8).sp, modifier = Modifier.weight(1f))
                Box(Modifier.glass(24.dp).clickable(role = Role.Button) {
                    context.startActivity(com.framelock.app.capture.MediaReviewActivity.intent(context, null))
                }.padding(horizontal = 17.dp, vertical = 14.dp)) {
                    Text("Gallery", color = Paper, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height((room * .48f - 46.dp).coerceAtLeast(100.dp)))
            Column(Modifier.widthIn(max = 490.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Ready to shoot?", color = Paper, fontWeight = FontWeight.Bold,
                    fontSize = 33.sp, lineHeight = 38.sp, letterSpacing = (-1).sp)
                Body("Record a video or take a photo. Turn on face guides for help with framing.", Paper)
                Spacer(Modifier.height(2.dp))
                Action("Open camera", Glyph.Camera) { open(com.framelock.app.capture.CaptureActivity::class.java) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StartTile("Projects", "Edit & export", Glyph.Slate, Modifier.weight(1f)) {
                        open(com.framelock.app.capture.FilmProjectActivity::class.java)
                    }
                    StartTile("Shot ideas", "Styles & tips", Glyph.Grid, Modifier.weight(1f)) {
                        open(com.framelock.app.CreativeActivity::class.java)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Label("Practise a conversation", Lime)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) { Action("9s demo", Glyph.Play, false, onClick = watch) }
                    Box(Modifier.weight(1f)) { Action("AR guide", Glyph.Mark, false, onClick = live) }
                }
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = explore),
                    contentAlignment = Alignment.Center) {
                    Text("Plan shots & review practice", color = Muted, fontSize = 14.sp)
                }
                Action("AR history", Glyph.Reviews, false, onClick = history)
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun StartTile(name: String, subtitle: String, icon: Glyph, modifier: Modifier, click: () -> Unit) {
    Column(modifier.glass(18.dp, true).clickable(role = Role.Button, onClick = click).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Symbol(icon, 17.dp, Lime)
            Text(name, color = Paper, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        }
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
