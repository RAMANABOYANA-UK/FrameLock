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
internal fun Welcome(watch: () -> Unit, live: () -> Unit, explore: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val compact = maxHeight < 710.dp
        val shade = if (wide) Brush.horizontalGradient(
            0f to Ink, .42f to Ink.copy(.92f), .8f to Color.Transparent
        ) else Brush.verticalGradient(
            0f to Ink.copy(.35f), .32f to Color.Transparent,
            .46f to Ink.copy(.22f), .65f to Ink.copy(.97f), 1f to Ink
        )
        Column(Modifier.fillMaxSize().background(shade).windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState()).padding(horizontal = 26.dp, vertical = if (compact) 12.dp else 24.dp),
            horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Symbol(Glyph.Mark, 26.dp, Lime)
                Text("FrameLock", color = Paper, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.8).sp)
            }
            Spacer(Modifier.height(if (wide) 18.dp else this@BoxWithConstraints.maxHeight * (if (compact) .35f else .415f)))
            Column(Modifier.widthIn(max = if (wide) 360.dp else 480.dp).fillMaxWidth()) {
                Text("Film a conversation", fontSize = if (compact) 29.sp else 34.sp, lineHeight = 38.sp,
                    letterSpacing = (-1.2).sp, color = Paper, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text("Switch camera angles without making the actors look like they swapped seats. FrameLock shows you where to stand.",
                    color = Muted, fontSize = 16.sp, lineHeight = 23.sp)
                Spacer(Modifier.height(if (compact) 18.dp else 26.dp))
                Action("Watch the 9-second demo", Glyph.Play, onClick = watch)
                Spacer(Modifier.height(10.dp))
                Action("Use my camera", Glyph.Camera, primary = false, onClick = live)
                Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = explore),
                    contentAlignment = Alignment.Center) {
                    Text("Explore demo shots", color = Paper, fontSize = 14.sp)
                }
            }
        }
    }
}
