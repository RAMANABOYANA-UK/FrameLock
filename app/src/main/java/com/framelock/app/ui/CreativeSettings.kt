package com.framelock.app.ui

import androidx.activity.compose.BackHandler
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
    StudioTheme(still(1), null) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(18.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RoundAction(Glyph.Back, "Back", onClick = onBack)
                Text("Settings", color = Paper, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
            Label("Experience", Lime)
            Body("Choose how much guidance you want to see.")
            Experience.entries.forEach { level ->
                Column(Modifier.fillMaxWidth().glass(22.dp, dense = true).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(level.name.lowercase().replaceFirstChar(Char::uppercase), color = Paper,
                        fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Body(when (level) {
                        Experience.BEGINNER -> "Simple shooting instructions and essential controls."
                        Experience.CREATOR -> "More creative options and guidance."
                        Experience.PRO -> "Detailed measurements and camera diagnostics."
                    })
                    Action(if (current == level) "Selected" else "Use this experience", Glyph.Check,
                        primary = current == level, enabled = current != level) { onLevel(level) }
                }
            }
            val context = androidx.compose.ui.platform.LocalContext.current
            val prefs = context.getSharedPreferences("creative", 0)
            Pane("Guidance & appearance") {
                listOf("haptics" to "Vibrate on crossing", "voice" to "Read practice instructions", "contrast" to "Reduce background detail").forEach { (key, name) ->
                    var checked by remember { mutableStateOf(prefs.getBoolean(key, key == "haptics")) }
                    ToggleRow(name, checked) {
                        checked = it
                        prefs.edit().putBoolean(key, it).apply()
                    }
                }
                Body("Voice uses an installed offline voice during AR practice.")
            }
            Pane("Storage & privacy") {
                val space = remember { context.filesDir.usableSpace / 1048576 }
                Body("$space MB free · Captures and references are stored on this device. Share only the media you choose.")
                Action("Manage storage & permissions", Glyph.Settings, false) {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:${context.packageName}")))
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
    StudioTheme(R.drawable.cafe_master, null) {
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
