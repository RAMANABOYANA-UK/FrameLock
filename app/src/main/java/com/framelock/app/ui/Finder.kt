package com.framelock.app.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framelock.app.CameraStatus
import com.framelock.app.FinderState
import com.framelock.app.LineWarning

@Composable
internal fun Finder(
    state: FinderState, demo: Boolean, camera: CameraStatus, grid: Boolean, safeRoute: Boolean, faceTip: String?,
    onMode: (Boolean) -> Unit, onRetry: () -> Unit, onPlace: (Float, Float) -> Unit,
    onGrid: () -> Unit, onPanel: (Panel) -> Unit, onCapture: () -> Unit, onShutter: () -> Unit
) {
    val unavailable = !demo && camera != CameraStatus.READY
    val placing = !demo && !unavailable && state.actors.b == null
    val warning = state.warning
    val color by animateColorAsState(Color(warning.color), tween(220), label = "Line state")
    val danger = warning == LineWarning.AMBER || warning == LineWarning.RED
    Box(Modifier.fillMaxSize()) {
        if (unavailable) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF243337), Ink))))
        } else {
            if (placing) {
                // The unpadded root matches the AR surface's hit-test coordinate system.
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onPlace(it.x, it.y) } })
            }
            if (grid) Grid()
            if (danger) {
                Box(Modifier.fillMaxSize().border(3.dp, color).background(
                    Brush.verticalGradient(0f to color.copy(.24f), .24f to Color.Transparent,
                        .76f to Color.Transparent, 1f to color.copy(.18f))
                ))
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val landscape = maxWidth > maxHeight
            val compact = maxHeight < 690.dp || maxWidth < 360.dp
            val gap = if (compact) 12.dp else 20.dp
            val rail = if (landscape && !unavailable) 106.dp else 0.dp
            Column(Modifier.fillMaxSize().padding(start = gap, top = gap, end = gap + rail, bottom = gap)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Symbol(Glyph.Mark, if (compact) 24.dp else 28.dp, Lime)
                        Spacer(Modifier.width(9.dp))
                        Text("FrameLock", color = Paper, fontSize = if (compact) 19.sp else 22.sp,
                            fontWeight = FontWeight.Bold, letterSpacing = (-.75).sp, maxLines = 1)
                    }
                    if (state.recording) {
                        Row(Modifier.glass(22.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Dot(Coral)
                            Label(if (demo) "Demo" else "Path", Paper)
                            TimeLabel(clock(state.elapsedMs))
                        }
                    } else ModeSwitch(demo, onMode)
                }
                if (unavailable) {
                    CameraMessage(camera, onRetry, onCapture) { onMode(true) }
                } else {
                    Spacer(Modifier.height(if (compact) 10.dp else 24.dp))
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f).padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LineIndicator(state, color)
                            if (!state.recording) {
                                Box(Modifier.glass(20.dp).clickable(role = Role.Button) { onPanel(Panel.COACH) }
                                    .heightIn(min = 48.dp).padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center) {
                                    Text("Shot coach  ›", color = Lime, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                            } else if (!danger && faceTip != null) {
                                Text(faceTip, color = Paper, fontSize = 13.sp,
                                    modifier = Modifier.glass(16.dp).padding(horizontal = 12.dp, vertical = 7.dp))
                            }
                            if (danger || state.shot.intentionalLineCross) {
                                val text = when (warning) {
                                    LineWarning.RED -> "Return to the locked side"
                                    LineWarning.AMBER -> "Stay on this side"
                                    else -> "Crossing allowed"
                                }
                                Text(text, color = Paper, fontSize = 13.sp,
                                    modifier = Modifier.glass(16.dp).padding(horizontal = 12.dp, vertical = 7.dp))
                            }
                            if (!demo && !danger && state.hasLock) {
                                val route = state.spatialRoute(state.actors.a)
                                val correction = when {
                                    !state.ready -> "Tracking unavailable"
                                    route?.aligned == true -> "Close to target"
                                    else -> route?.hint
                                }
                                correction?.let {
                                    Text(it, color = Paper, fontSize = 13.sp,
                                        modifier = Modifier.glass(16.dp).padding(horizontal = 12.dp, vertical = 7.dp))
                                }
                            }
                        }
                        if (state.actors.b != null) {
                            Box(Modifier.size(if (compact) 104.dp else 124.dp, if (compact) 84.dp else 102.dp)
                                .glass(20.dp).clickable(role = Role.Button, onClickLabel = "Expand map") {
                                    onPanel(Panel.MAP)
                                }) {
                                AxisMap(state.actors, state.pose, state.evaluation?.legalSide, color,
                                    Modifier.fillMaxSize(), smooth = demo && state.recording)
                            }
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        if (!landscape) Marks()
                        if (placing) {
                            val first = state.actors.a == null
                            val name = if (first) state.scene.actorAName else state.scene.actorBName
                            Column(Modifier.glass(20.dp).padding(horizontal = 20.dp, vertical = 13.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Label(if (first) "1 / 2   •   Actor A" else "2 / 2   •   Actor B", Lime)
                                Spacer(Modifier.height(5.dp))
                                Text("Tap the floor at $name’s feet", color = Paper, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Label("Shot ${two(state.shot.shotNumber)} / ${two(state.scene.shots.size)}    •    Take ${two(state.nextTake)}", Lime)
                            Spacer(Modifier.height(4.dp))
                            Crossfade(state.shot.title, animationSpec = tween(220), label = "Shot title") {
                                Text(title(it), color = Paper, fontWeight = FontWeight.SemiBold,
                                    fontSize = if (compact) 24.sp else 30.sp, letterSpacing = (-.8).sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (demo && safeRoute) Text("Safe route", color = Mint, fontSize = 13.sp)
                        }
                        if (!state.recording) {
                            val context = androidx.compose.ui.platform.LocalContext.current
                            if (state.idle) {
                                Box(Modifier.glass(24.dp).clickable {
                                    context.startActivity(android.content.Intent(context, com.framelock.app.CreativeActivity::class.java))
                                }.padding(horizontal = 14.dp, vertical = 15.dp)) { Label("Create", Lime) }
                                Spacer(Modifier.width(8.dp))
                            }
                            RoundAction(Glyph.Grid, if (grid) "Hide grid" else "Show grid", grid, onGrid)
                            Spacer(Modifier.width(8.dp))
                            RoundAction(Glyph.Settings, "Camera tools") { onPanel(Panel.TOOLS) }
                        }
                    }
                    if (demo || state.idle) {
                        Spacer(Modifier.height(8.dp))
                        Action("Shoot this shot", Glyph.Camera, enabled = !state.busy, onClick = onCapture)
                    }
                    if (!landscape) {
                        Spacer(Modifier.height(if (compact) 12.dp else 21.dp))
                        Dock(state, demo, false, onPanel, onShutter)
                    }
                }
            }
            if (landscape && !unavailable) {
                Box(Modifier.align(Alignment.CenterEnd).padding(end = gap, top = 8.dp, bottom = 8.dp)) {
                    Dock(state, demo, true, onPanel, onShutter)
                }
            }
        }
    }
}

@Composable
private fun ModeSwitch(demo: Boolean, onMode: (Boolean) -> Unit) {
    val position by animateDpAsState(if (demo) 0.dp else 71.dp, tween(240), label = "Camera mode")
    Box(Modifier.glass(24.dp).padding(4.dp)) {
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(position.roundToPx(), 0) }
            .size(71.dp, 40.dp).background(Paper, CircleShape))
        Row(Modifier.selectableGroup()) {
            listOf(true, false).forEach { item ->
                val selected = demo == item
                Box(Modifier.size(71.dp, 40.dp).clip(CircleShape)
                    .selectable(selected, role = Role.RadioButton) { onMode(item) },
                    contentAlignment = Alignment.Center) {
                    Text(if (item) "Demo" else "Live AR", color = if (selected) Ink else Paper,
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun LineIndicator(state: FinderState, color: Color) {
    val label = when {
        !state.ready && state.actors.a != null -> "Tracking lost"
        !state.ready -> "Finding floor"
        state.actors.b == null -> "Mark actors"
        !state.hasLock -> "Ready to lock"
        else -> state.warning.label
    }
    Column(Modifier.glass(20.dp).padding(horizontal = 15.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            Box(Modifier.size(16.dp).background(color.copy(.18f), CircleShape), contentAlignment = Alignment.Center) {
                Dot(color)
            }
            Text(label, color = color, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        }
        Spacer(Modifier.height(3.dp))
        val sub = when {
            !state.ready -> "Move slowly"
            state.actors.b == null -> "Tap the floor"
            !state.hasLock -> "Choose your side"
            else -> "${meters(state.evaluation?.absoluteDistanceMeters ?: 0.0)} to line"
        }
        Text(sub, color = Paper, fontSize = 13.sp, letterSpacing = .1.sp)
    }
}

@Composable
private fun Marks() {
    Canvas(Modifier.fillMaxSize().padding(vertical = 18.dp)) {
        if (size.height < 65.dp.toPx()) return@Canvas
        val length = 17.dp.toPx()
        val color = Color.White.copy(.65f)
        val stroke = 1.5.dp.toPx()
        for (i in 0..1) for (j in 0..1) {
            val base = Offset(i * size.width, j * size.height)
            drawLine(color, base, base + Offset(if (i == 0) length else -length, 0f), stroke)
            drawLine(color, base, base + Offset(0f, if (j == 0) length else -length), stroke)
        }
        val dx = Offset(7.dp.toPx(), 0f)
        val dy = Offset(0f, dx.x)
        drawLine(color, center - dx, center + dx, 1.dp.toPx())
        drawLine(color, center - dy, center + dy, 1.dp.toPx())
    }
}

@Composable
private fun Grid() {
    Canvas(Modifier.fillMaxSize()) {
        for (i in 1..2) {
            val x = size.width * i / 3
            val y = size.height * i / 3
            drawLine(Color.White.copy(.4f), Offset(x, 0f), Offset(x, size.height), .75.dp.toPx())
            drawLine(Color.White.copy(.4f), Offset(0f, y), Offset(size.width, y), .75.dp.toPx())
        }
    }
}

@Composable
private fun Dock(state: FinderState, demo: Boolean, vertical: Boolean,
                 onPanel: (Panel) -> Unit, onShutter: () -> Unit) {
    val recording = state.recording
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .9f else 1f, tween(120), label = "Shutter press")
    val progress by animateFloatAsState(
        if (recording && state.replayDurationMs > 0) state.elapsedMs.toFloat() / state.replayDurationMs else 0f,
        tween(if (recording) 290 else 0, easing = LinearEasing), label = "Demo progress"
    )
    val enabled = recording || (state.ready && state.actors.b != null && state.idle)
    val label = when {
        recording -> "End take"
        demo -> "Play demo"
        state.actors.b == null -> "Setup"
        !state.hasLock -> if (state.locked.isEmpty()) "Lock all" else "Lock shot"
        else -> "Track take"
    }
    val tint by animateColorAsState(when {
        recording -> Coral
        !enabled -> Muted.copy(.45f)
        else -> Lime
    }, label = "Capture color")
    val shots = @Composable {
        Tool(Glyph.Slate, "Shot list", enabled = state.idle) { onPanel(Panel.SHOTS) }
    }
    val reviews = @Composable {
        Tool(Glyph.Reviews, "Reviews", state.takes.size, state.idle) { onPanel(Panel.TAKES) }
    }
    val capture = @Composable {
        Column(Modifier.clip(RoundedCornerShape(22.dp)).clickable(
            enabled = enabled, role = Role.Button, onClick = onShutter,
            interactionSource = interaction, indication = null
        ).padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(if (vertical) 66.dp else 76.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .border(2.dp, if (recording && demo) Hairline else tint.copy(.82f), CircleShape),
                contentAlignment = Alignment.Center) {
                if (recording && demo) {
                    Canvas(Modifier.fillMaxSize().padding(1.dp)) {
                        drawArc(tint, -90f, 360f * progress, false, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
                Box(Modifier.fillMaxSize().padding(6.dp).background(tint, CircleShape))
                val icon = when {
                    recording -> Glyph.Stop
                    demo -> Glyph.Play
                    !state.hasLock -> Glyph.Lock
                    else -> Glyph.Mark
                }
                Crossfade(icon, animationSpec = tween(160), label = "Capture action") { Symbol(it, 27.dp, Ink) }
            }
            Text(label, color = if (enabled) Paper else Muted, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
    }
    if (vertical) {
        Column(Modifier.width(96.dp).heightIn(max = 380.dp).fillMaxHeight().glass(32.dp).padding(vertical = 5.dp),
            verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
            shots()
            capture()
            reviews()
        }
    } else {
        Row(Modifier.fillMaxWidth().glass(34.dp).padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { shots() }
            capture()
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { reviews() }
        }
    }
}

@Composable
private fun Tool(icon: Glyph, name: String, count: Int = 0, enabled: Boolean, onClick: () -> Unit) {
    val color = Paper.copy(if (enabled) 1f else .42f)
    Column(Modifier.clip(RoundedCornerShape(17.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Symbol(icon, 25.dp, color)
            if (count > 0) {
                Box(Modifier.offset(x = 15.dp, y = (-10).dp).background(Lime, CircleShape)
                    .sizeIn(minWidth = 17.dp, minHeight = 17.dp), contentAlignment = Alignment.Center) {
                    Text("$count", color = Ink, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                }
            }
        }
        Text(name, color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ColumnScope.CameraMessage(camera: CameraStatus, retry: () -> Unit, capture: () -> Unit, demo: () -> Unit) {
    val (title, body) = when (camera) {
        CameraStatus.DENIED -> "Camera access" to "Allow camera access to mark your actors and track your shot."
        CameraStatus.UNAVAILABLE -> "AR isn’t supported" to "Use the demo here or open Live AR on an ARCore-compatible phone."
        CameraStatus.INSTALLING -> "Setting up AR" to "Finish installing Google Play Services for AR, then try again."
        CameraStatus.ERROR -> "Camera unavailable" to "Close other camera apps and check Google Play Services for AR."
        else -> "Opening camera" to "Allow camera access to start tracking."
    }
    Column(Modifier.weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 380.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Symbol(Glyph.Camera, 36.dp, Lime)
        Text(title, color = Paper, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Text(body, color = Muted, fontSize = 15.sp, textAlign = TextAlign.Center)
        if (camera != CameraStatus.UNAVAILABLE && camera != CameraStatus.STARTING) {
            Action(if (camera == CameraStatus.DENIED) "Enable camera" else "Try again", onClick = retry)
        }
        Action("Back to demo", Glyph.Play, primary = false, onClick = demo)
        Action("Shoot this shot", Glyph.Camera, onClick = capture)
    }
}
