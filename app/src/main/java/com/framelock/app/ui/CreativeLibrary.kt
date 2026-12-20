package com.framelock.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.drawscope.scale
import com.framelock.app.capture.poseArt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    LightStatusBar()
    BackHandler(onBack = onBack)
    StudioTheme(null, null) {
        Column(Modifier.fillMaxSize().background(CanvasWhite).safeDrawingPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.padding(top=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                RoundAction(Glyph.Back,"Back",onClick=onBack)
                Text("Shot library",fontSize=28.sp,color=Graphite,fontWeight=FontWeight.Bold,letterSpacing=(-1).sp)
            }
            OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,
                placeholder={Text("Search by shot or technique",color=Graphite.copy(.6f))},
                shape=RoundedCornerShape(18.dp),colors=OutlinedTextFieldDefaults.colors(
                    focusedTextColor=Graphite,unfocusedTextColor=Graphite,unfocusedBorderColor=Outline,
                    focusedBorderColor=Orange,focusedContainerColor=Color.White,unfocusedContainerColor=Color.White))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf(null) + ShotCategory.entries).forEach { item ->
                    Box(Modifier.clip(RoundedCornerShape(24.dp)).background(if(category==item) Orange else Outline).clickable { category = item }.padding(14.dp)) {
                        Label(item?.name ?: "All", Graphite)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).background(Graphite,RoundedCornerShape(18.dp))) {
                    Action(difficulty, primary = false) {
                        val values = listOf("All levels", "Beginner", "Creator", "Advanced")
                        difficulty = values[(values.indexOf(difficulty) + 1) % values.size]
                    }
                }
                Box(Modifier.weight(1f).background(Graphite,RoundedCornerShape(18.dp))) {
                    Action(guidance, primary = false) {
                        val values = listOf("Any guidance", "Live guided", "Guided practice", "Learn only")
                        guidance = values[(values.indexOf(guidance) + 1) % values.size]
                    }
                }
            }
            Label("${matches.size} shots", Graphite)
            if (matches.isEmpty()) Body("No matching shots. Try a different search or filter.",Graphite)
            LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 20.dp)) {
                items(matches, key = { it.id }) { shot ->
                    Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White).border(1.dp,Outline,RoundedCornerShape(20.dp)).clickable { onShot(shot) }.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        val preview=Modifier.fillMaxWidth().height(114.dp).clip(RoundedCornerShape(14.dp)).background(Ink)
                        if(shot.category.name=="SIZE" || shot.id in setOf("two_shot","single","profile","three_quarter","square_portrait")) {
                            androidx.compose.foundation.Canvas(preview) {
                                val scale=when(shot.id) {
                                    "extreme_close_up" -> 4.5f
                                    "close_up" -> 3.1f
                                    "medium_close_up" -> 2.3f
                                    "medium","square_portrait" -> 1.8f
                                    "medium_wide","cowboy" -> 1.3f
                                    "extreme_wide" -> .42f
                                    "wide" -> .65f
                                    else -> 1f
                                }
                                val pose=when(shot.id) {
                                    "two_shot","over_the_shoulder" -> com.framelock.app.capture.Look.PAIR
                                    "insert" -> com.framelock.app.capture.Look.PRODUCT
                                    "profile","three_quarter" -> com.framelock.app.capture.Look.CINEMA
                                    else -> com.framelock.app.capture.Look.WORK
                                }
                                scale(scale,scale,androidx.compose.ui.geometry.Offset(center.x,size.height*.11f)) {
                                    poseArt(pose,Orange)
                                }
                            }
                        } else AndroidView(factory = { ShotIllustrationView(it, shot.id) },modifier=preview)
                        Text(shot.name, color = Graphite, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text(friendlyDescription(shot),fontSize=13.sp,lineHeight=18.sp,color=Graphite.copy(.76f),maxLines=3,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Label(guidanceLabel(shot), Color(0xFFA04A00), 10)
                        Label(shotDifficulty(shot), Graphite, 10)
                        ShotInstructionVoice(shot.id,shot.howToShoot)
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
                Pane("Pose & direction") { Body(poseDirection(shot.id), Paper) }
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

internal fun poseDirection(id:String):String = when(id) {
    "wide","extreme_wide","environmental_portrait","panorama","horizon" -> "Separate your arms from your waist. Stand against a clear part of the scene and leave space around your feet."
    "full","medium_wide","cowboy","vertical_safe_zones","photo_4_3" -> "Put one foot forward, soften the front knee and angle your shoulders. Keep hands away from the frame edge."
    "medium","medium_close_up","square_portrait","single","clean_single" -> "Turn slightly toward the soft light. Drop your shoulders and bring your chin forward a little."
    "close_up","extreme_close_up","reaction","rack_focus" -> "Keep your eyes on one mark. Relax your jaw, breathe out and hold the expression through the cut."
    "over_the_shoulder","reverse","dirty_single","two_shot","master" -> "Turn toward your partner. Keep eyes on each other and repeat the same hand positions on the reverse angle."
    "group","layers" -> "Stagger the rows and turn slightly inward. Check that everyone can see the lens."
    "insert","cutaway","macro" -> "Rest your wrist on a surface. Turn the detail toward the light and keep fingers clear of it."
    "profile","silhouette" -> "Turn side-on so your nose clears the far cheek. Separate your arms from your body for a clear outline."
    "rear_view","pov","leading_lines" -> "Face your destination. Keep shoulders relaxed and follow a fixed line through the scene."
    "ground_level","low_angle","worm_eye","pedestal" -> "Plant your feet apart, lengthen your spine and keep your gaze just above the camera."
    "high_angle","birds_eye" -> "Spread your hands slightly away from your torso. Look up with your eyes before lifting your chin."
    "dutch","diagonal","three_quarter" -> "Turn your hips away, bring the nearer shoulder forward and keep your head relaxed."
    "pan","tilt","whip_pan","handheld","tracking","truck","slow_motion" -> "Rehearse a start and end mark. Walk at a repeatable pace with relaxed arms and hold the final pose."
    "arc","drone_orbit" -> "Stay on your mark. Look at a fixed point so the moving camera reveals a new angle."
    "dolly","push_in","pull_out","dolly_in","dolly_out","dolly_zoom","zoom" -> "Keep feet and chin still. Change expression gradually as the frame tightens or opens up."
    "thirds","negative_space","lead_room","golden_ratio" -> "Stand off centre. Angle your face into the open space and place the nearer eye near the upper third."
    "static","long_exposure","time_lapse" -> "Choose a comfortable stance you can hold. Brace your elbows and relax your shoulders."
    else -> "Centre your shoulders, keep your chin level and leave space above your hair. Keep both hands inside the frame."
}
