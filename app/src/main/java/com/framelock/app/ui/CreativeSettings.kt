package com.framelock.app.ui

import androidx.core.net.toUri
import androidx.core.content.edit
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framelock.app.Experience
import com.framelock.app.R

@Composable
internal fun CreativeSettings(current: Experience, onBack: () -> Unit, onLevel: (Experience) -> Unit,
                             onDiagnostics: () -> Unit, onIntroduction: () -> Unit) {
    BackHandler(onBack = onBack)
    StudioTheme(null, null) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(18.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RoundAction(Glyph.Back, "Back", onClick = onBack)
                Text("Settings", color = Paper, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
            Label("Experience", Lime)
            Body("Choose how much guidance you want to see.")
            Experience.entries.forEach { level ->
                val selected=current==level
                Row(Modifier.fillMaxWidth().background(if(selected) Lime else Paper.copy(.08f),RoundedCornerShape(22.dp))
                    .clickable { onLevel(level) }.padding(16.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                    val tint=if(selected) Ink else Paper
                    Symbol(if(selected) Glyph.Check else Glyph.Next,22.dp,tint)
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text(level.name.lowercase().replaceFirstChar(Char::uppercase),color=tint,fontSize=18.sp,fontWeight=FontWeight.Bold)
                        Body(when(level) {
                            Experience.BEGINNER -> "Step-by-step shooting instructions"
                            Experience.CREATOR -> "Creative tools and visual guides"
                            Experience.PRO -> "Measurements and camera diagnostics"
                        },tint)
                    }
                }
            }
            val context = androidx.compose.ui.platform.LocalContext.current
            val prefs = context.getSharedPreferences("creative", 0)
            Pane("Guidance & appearance") {
                listOf("haptics" to "Vibrate on crossing", "voice" to "Read practice instructions", "contrast" to "Reduce background detail").forEach { (key, name) ->
                    var checked by remember { mutableStateOf(prefs.getBoolean(key, key == "haptics")) }
                    ToggleRow(name, checked) {
                        checked = it
                        prefs.edit { putBoolean(key, it) }
                    }
                }
                Body("Voice uses an installed offline voice during AR practice.")
            }
            Pane("Storage & privacy") {
                val space = remember { android.os.StatFs(context.filesDir.absolutePath).availableBytes / 1048576 }
                Body("$space MB free · Captures and references are stored on this device. Share only the media you choose.")
                Action("Manage storage & permissions", Glyph.Settings, false) {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        "package:${context.packageName}".toUri()))
                }
            }
            Pane("About FrameLock") {
                Body("Version ${com.framelock.app.BuildConfig.VERSION_NAME} · Demo uses a sample walk. Live AR measures movement. Quick Camera saves photos and videos.")
                Body("For a stable start, use a well-lit floor. If tracking is unavailable, use Quick Camera from Create.")
            }
            if (current == Experience.PRO) Action("Camera diagnostics", Glyph.Info, primary = false, onClick = onDiagnostics)
            Action("Show introduction", Glyph.Play, primary = false, onClick = onIntroduction)
        }
    }
}

@Composable
internal fun CreativeWelcome(page: Int, title: String, description: String, onContinue: () -> Unit, onSkip: () -> Unit) {
    StudioTheme(null, null) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Symbol(Glyph.Mark, 30.dp, Lime)
                Label("FrameLock", Paper)
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.fillMaxWidth().glass(24.dp, dense = true).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Label("Welcome · ${page + 1} of 3", Lime)
                Text(title, color = Paper, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
                Body(description)
                Action(if (page == 2) "Get started" else "Continue", Glyph.Next, onClick = onContinue)
                Action("Skip introduction", primary = false, onClick = onSkip)
            }
        }
    }
}
