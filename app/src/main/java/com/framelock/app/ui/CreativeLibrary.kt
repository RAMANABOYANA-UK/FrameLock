package com.framelock.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.framelock.app.*
import com.framelock.core.model.*

@Composable
internal fun CreativeLibrary(shots: List<ShotType>, initial: ShotCategory?, recent: String?,
                             onBack: () -> Unit, onShot: (ShotType) -> Unit) {
    var category by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    var difficulty by remember { mutableStateOf("All levels") }
    var guidance by remember { mutableStateOf("Any guidance") }
    val matches = remember(shots, query, category, difficulty, guidance, recent) {
        filterShots(shots, query, category, difficulty, guidance)
            .sortedWith(compareByDescending<ShotType> { it.id == recent }.thenBy { shotDifficulty(it) != "Beginner" }.thenBy { it.name })
    }
    BackHandler(onBack = onBack)
    StudioTheme(null, null) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CreativeHeader("Shot library", onBack)
            Field("Search shots", query) { query = it }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf(null) + ShotCategory.entries).forEach { item ->
                    Box(Modifier.glass(18.dp, category == item).clickable { category = item }.padding(14.dp)) {
                        Label(item?.name ?: "All", if (category == item) Lime else Paper)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    Action(difficulty, primary = false) {
                        val values = listOf("All levels", "Beginner", "Creator", "Advanced")
                        difficulty = values[(values.indexOf(difficulty) + 1) % values.size]
                    }
                }
                Box(Modifier.weight(1f)) {
                    Action(guidance, primary = false) {
                        val values = listOf("Any guidance", "Live guided", "Guided practice", "Learn only")
                        guidance = values[(values.indexOf(guidance) + 1) % values.size]
                    }
                }
            }
            Label("${matches.size} shots", Lime)
            if (matches.isEmpty()) Body("No matching shots. Try a different search or filter.")
            LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 20.dp)) {
                items(matches, key = { it.id }) { shot ->
                    Column(Modifier.glass(20.dp, dense = true).clickable { onShot(shot) }.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        AndroidView(factory = { ShotIllustrationView(it, shot.id) }, modifier = Modifier.fillMaxWidth().height(96.dp))
                        Text(shot.name, color = Paper, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Body(friendlyDescription(shot))
                ShotInstructionVoice(shot.id,shot.howToShoot)
                        Label(guidanceLabel(shot), Lime, 10)
                        Label(shotDifficulty(shot), Muted, 10)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CreativeGuide(shot: ShotType, onBack: () -> Unit, onCapture: () -> Unit,
                           onPractice: () -> Unit, onDetails: () -> Unit) {
    BackHandler(onBack = onBack)
    StudioTheme(null, null) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CreativeHeader("Shot guide", onBack)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Label("${shotDifficulty(shot)} · ${guidanceLabel(shot)}", Lime)
                Text(shot.name, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Paper)
                Body(friendlyDescription(shot))
                Column(Modifier.fillMaxWidth().glass(22.dp).padding(10.dp)) {
                    val visual=remember(shot) { com.framelock.app.vision.visualRecipe(shot) }
                    var speed by remember(shot.id) { mutableStateOf(1.0) }
                    if (visual.spatialInstruction) {
                        Label("Illustrated rehearsal · Drag to rotate · Tap to replay", Lime)
                        AndroidView(factory = { com.framelock.app.HolographicPreviewView(it, shot.id,visual) },
                            update = { it.speedMultiplier=speed },
                            modifier = Modifier.fillMaxWidth().height(210.dp))
                        if(shot.category==com.framelock.core.model.ShotCategory.MOVEMENT) {
                            Action(if(speed==1.0) "Playback · Normal" else "Playback · Slow",primary=false) { speed=if(speed==1.0) .5 else 1.0 }
                        }
                    } else {
                        AndroidView(factory = { ShotIllustrationView(it, shot.id) }, modifier = Modifier.fillMaxWidth().height(210.dp))
                    }
                }
                Pane("When to use it") { Body(whenToUse(shot), Paper) }
                Label("How to shoot · Tap each step as you go", Lime)
                var stepIndex by remember(shot.id) { mutableIntStateOf(0) }
                Meter(stepIndex.toFloat() / shot.howToShoot.size.coerceAtLeast(1))
                shot.howToShoot.forEachIndexed { index, step ->
                    Row(Modifier.fillMaxWidth().glass(18.dp).clickable {
                        stepIndex = if (index < stepIndex) index else index + 1
                    }.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (index < stepIndex) Symbol(Glyph.Check, 18.dp, Lime) else Label("${index + 1}", Lime)
                        Body(step, Paper)
                    }
                }
                Body(when (shot.guidanceLevel) {
                    GuidanceLevel.LIVE -> "Live checks require supported measurements."
                    GuidanceLevel.FRAMING_GUIDE -> "Use the visual guide while composing."
                    GuidanceLevel.REFERENCE -> "This technique is educational and cannot be checked by your phone."
                })
                Action("Learn more", Glyph.Info, primary = false, onClick = onDetails)
            }
            Action("Try this shot", Glyph.Camera, onClick = onCapture)
            if (shot.id in spatialPracticeIds) {
                Action("Spatial Director · AR practice", Glyph.Mark, primary = false, onClick = onPractice)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CreativeHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RoundAction(Glyph.Back, "Back", onClick = onBack)
        Text(title, color = Paper, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    }
}
