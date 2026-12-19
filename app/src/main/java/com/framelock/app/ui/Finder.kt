package com.framelock.app.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framelock.app.CameraStatus
import com.framelock.app.FinderState
import com.framelock.app.LineWarning

@Composable
internal fun Finder(
    state: FinderState, demo: Boolean, camera: CameraStatus, floorReady: Boolean, grid: Boolean, safeRoute: Boolean, faceTip: String?,
    home: () -> Unit, onRetry: () -> Unit, onPlace: (Float, Float) -> Unit,
    onPanel: (Panel) -> Unit, onCapture: () -> Unit, onShutter: () -> Unit
) {
    val unavailable = !demo && camera != CameraStatus.READY
    val placing = !demo && !unavailable && state.actors.b == null
    var viewport by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val mark = { onPlace(viewport.width * .5f, viewport.height * .42f) }
    val warning = state.warning
    val color by animateColorAsState(Color(warning.color), tween(220), label = "Line state")
    val danger = warning == LineWarning.AMBER || warning == LineWarning.RED
    Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }) {
        if (unavailable) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF243337), Ink))))
        } else {
            if (placing && state.ready && !state.actors.refining) {
                Canvas(Modifier.fillMaxSize()) {
                    val target = Offset(size.width * .5f, size.height * .42f)
                    val tone = if (floorReady) Mint else Paper
                    drawCircle(Ink.copy(.6f), 21.dp.toPx(), target)
                    drawCircle(tone, 18.dp.toPx(), target, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                    drawCircle(tone, 4.dp.toPx(), target)
                }
                // The unpadded root matches the AR surface's hit-test coordinate system.
                Box(Modifier.fillMaxSize().pointerInput(floorReady) {
                    detectTapGestures {
                        if (floorReady) onPlace(it.x, it.y)
                    }
                })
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
            val wide = maxWidth > maxHeight
            val inset = if (maxHeight < 680.dp) 12.dp else 20.dp
            val showMap = state.actors.b != null && !state.actors.refining && !unavailable
            val mode = if (demo) "Demo" else "AR guide"
            Column(Modifier.fillMaxSize().padding(inset)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!state.recording) RoundAction(Glyph.Back, "Home", onClick = home)
                    if (state.recording) Dot(if (demo) Lime else Coral)
                    Text(mode, color = Paper, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    if (state.recording) TimeLabel(clock(state.elapsedMs))
                    Spacer(Modifier.weight(1f))
                    if (!demo && state.idle && !unavailable) {
                        val context = androidx.compose.ui.platform.LocalContext.current
                        RoundAction(Glyph.Camera, "Open camera without AR") {
                            context.startActivity(android.content.Intent(context, com.framelock.app.capture.CaptureActivity::class.java))
                        }
                    }
                    if (!state.recording && !unavailable) RoundAction(Glyph.Settings, "Camera tools") { onPanel(Panel.TOOLS) }
                }
                if (unavailable) {
                    CameraMessage(camera, onRetry, onCapture, home)
                } else {
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (grid && !placing) Marks()
                        if (showMap) {
                            Box(Modifier.align(Alignment.TopEnd)
                                .size(if (wide) 130.dp else 112.dp, if (wide) 105.dp else 94.dp)
                                .glass(18.dp).clickable(enabled = state.idle, role = Role.Button, onClickLabel = "Expand map") {
                                    onPanel(Panel.MAP)
                                }) {
                                AxisMap(state.actors, state.pose, state.evaluation?.legalSide, color,
                                    Modifier.fillMaxSize(), smooth = demo && state.recording)
                            }
                            if (!wide && state.hasLock) {
                                Row(Modifier.glass(22.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Dot(color)
                                    Text(warning.label, color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        if (wide) {
                            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(.63f).verticalScroll(rememberScrollState())) {
                                Guidance(state, demo, safeRoute, faceTip, floorReady, mark, onPanel, onCapture, onShutter)
                            }
                        }
                    }
                    if (!wide) {
                        Box(Modifier.heightIn(max = this@BoxWithConstraints.maxHeight * .48f).verticalScroll(rememberScrollState())) {
                            Guidance(state, demo, safeRoute, faceTip, floorReady, mark, onPanel, onCapture, onShutter)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Guidance(state: FinderState, demo: Boolean, safeRoute: Boolean, face: String?, floorReady: Boolean, mark: () -> Unit,
                     panel: (Panel) -> Unit, capture: () -> Unit, shutter: () -> Unit) {
    val placing = !demo && state.actors.b == null
    val first = state.actors.a == null
    val name = if (first) "first person" else "second person"
    val tracking = state.recording
    val warning = state.warning
    val (heading, instruction) = when {
        !state.ready -> "Find the floor" to "Aim down. Move sideways slowly over a rug or a textured patch of floor."
        state.actors.refining -> "Checking floor position" to "Keep the spot in view and move sideways slowly. On shiny floors try a rug."
        placing && !floorReady -> "Find a patch of floor" to "Move slowly side to side. Aim the white circle at a rug or tile seam until it turns green."
        placing -> "Mark the $name" to if (first)
            "Aim the green circle at their feet. Practising alone? Use a chair."
        else "Aim at the other person’s feet, at least 30 cm from the first mark."
        !state.hasLock -> "Choose your camera side" to "Stand where you can see both actors. Stay more than 25 cm from the line between them."
        warning == LineWarning.RED -> "Camera crossed the line" to if (demo)
            if (state.shot.subject == com.framelock.core.model.SubjectFocus.BOTH)
                "See how the actors switched sides? This is a simulated cut."
            else "This would reverse the actor’s screen direction."
        else "Move back to the side where you started."
        warning == LineWarning.AMBER -> "Near the line" to "Stay on this side so the actors keep their places."
        demo && tracking && safeRoute -> "Watch the camera turn back" to "The dot stays on the same side of the dashed line."
        demo && tracking -> "Follow the moving dot" to "The dot is the camera. The dashed line connects actors A and B."
        tracking -> (face ?: "Stay on this side") to "Stop when you’re ready to review your camera path."
        demo -> title(state.shot.title) to "Choose a shot or play the camera movement."
        else -> title(state.shot.title) to "Track your movement. No video or audio is saved."
    }
    Column(Modifier.fillMaxWidth().glass(24.dp, dense = true).padding(horizontal = 18.dp, vertical = 14.dp)) {
        Label(when {
            placing -> if (first) "Step 1 of 3" else "Step 2 of 3"
            !state.hasLock -> "Step 3 of 3"
            demo && tracking -> "Camera path  /  Demo"
            else -> "Shot ${two(state.shot.shotNumber)}   /   Take ${two(state.nextTake)}"
        }, if (warning == LineWarning.RED) Coral else Lime)
        Spacer(Modifier.height(5.dp))
        Text(heading, color = Paper, fontWeight = FontWeight.SemiBold, fontSize = 21.sp,
            lineHeight = 25.sp, letterSpacing = (-.5).sp,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Spacer(Modifier.height(4.dp))
        Body(instruction)
        if (!demo && state.hasLock && state.ready && warning != LineWarning.RED && warning != LineWarning.AMBER) {
            state.spatialRoute(state.actors.a)?.let { route ->
                Body(if (route.aligned) "Close to target" else route.hint, Lime)
            }
        }
        if (!demo && (placing || state.actors.refining)) {
            Spacer(Modifier.height(10.dp))
            if (placing && floorReady && state.ready && !state.actors.refining) {
                Action("Mark $name", Glyph.Mark, onClick = mark)
            } else DirectCamera()
        } else if (!placing) {
            Spacer(Modifier.height(13.dp))
            val label = when {
                tracking -> if (demo) "End demo" else "Stop and review"
                demo -> if (safeRoute) "Play corrected demo" else "Play demo"
                !state.hasLock -> if (state.locked.isEmpty()) "Lock this side for all shots" else "Lock this side"
                else -> "Start tracking"
            }
            Action(label, when {
                tracking -> Glyph.Stop
                !state.hasLock -> Glyph.Lock
                else -> Glyph.Play
            }, primary = !tracking, enabled = tracking || (state.ready && state.idle), onClick = shutter)
        }
        if (demo || state.idle && !placing && !state.actors.refining) {
            Spacer(Modifier.height(6.dp))
            Action("Shoot this shot", Glyph.Camera, primary = false, enabled = !state.busy, onClick = capture)
        }
        if (!tracking) {
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                listOf("Shots" to Panel.SHOTS, "Shot coach" to Panel.COACH, "Reviews" to Panel.TAKES).forEach { (text, target) ->
                    Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = state.idle, role = Role.Button) { panel(target) },
                        contentAlignment = Alignment.Center) {
                        Text(text, color = Paper, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                    }
                }
            }
        }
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
        Action("Shoot this shot", Glyph.Camera, onClick = capture)
        Action("Back home", Glyph.Back, primary = false, onClick = demo)
    }
}
