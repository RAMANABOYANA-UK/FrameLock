package com.framelock.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framelock.app.R

/** The discovery screen uses the same photographic backdrop, symbols and glass as Studio. */
@Composable
internal fun CreativeHome(
    onCamera: () -> Unit, onBack: () -> Unit, onGallery: () -> Unit, onProjects: () -> Unit,
    onLibrary: () -> Unit, onMemory: () -> Unit, onSettings: () -> Unit,
    onDialogue: () -> Unit, onRecent: (() -> Unit)?,
    goals: List<Triple<String, String, () -> Unit>>
) {
    StudioTheme(R.drawable.cafe_master, null) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundAction(Glyph.Back, "Back to finder", onClick = onBack)
                Spacer(Modifier.width(9.dp))
                Text("Create", color = Paper, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                RoundAction(Glyph.Settings, "Settings", onClick = onSettings)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Label("Choose a workspace", Lime)
                Action("Quick Camera", Glyph.Camera, onClick = onCamera)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeTile("Cinematic projects", "Build your film", Glyph.Slate, Modifier.weight(1f), onProjects)
                    HomeTile("Shot library", "Explore 71 shots", Glyph.Grid, Modifier.weight(1f), onLibrary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeTile("Frame Memory", "Match a saved view", Glyph.Mark, Modifier.weight(1f), onMemory)
                    HomeTile("Conversation", "AR continuity", Glyph.Reviews, Modifier.weight(1f), onDialogue)
                }
                Action("Your captures", Glyph.Reviews, false, onClick = onGallery)
                Label("Learn filmmaking · Explore by goal", Lime)
                goals.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (name, description, action) ->
                            HomeTile(name, description, Glyph.Camera, Modifier.weight(1f), action)
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (onRecent != null) Action("Resume recent shot", Glyph.Retry, primary = false, onClick = onRecent)
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun HomeTile(name: String, description: String, glyph: Glyph, modifier: Modifier, action: () -> Unit) {
    Column(modifier.heightIn(min = 120.dp).glass(20.dp, dense = true).clickable(onClick = action).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Symbol(glyph, 25.dp, Lime)
        Text(name, color = Paper, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Body(description)
    }
}
