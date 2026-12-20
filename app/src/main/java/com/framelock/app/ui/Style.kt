package com.framelock.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framelock.app.R
import java.util.Locale
import kotlin.math.roundToInt

internal val Lime = Color(0xFFFFA126)
internal val Ink = Color(0xFF10100F)
internal val Paper = Color(0xFFF6F7F3)
internal val Muted = Color(0xFFC7C5C1)
internal val Mint = Color(0xFF68F6BA)
internal val Coral = Color(0xFFFF8074)
internal val Hairline = Color.White.copy(alpha = .15f)
internal val FrostPalette = darkColorScheme(
    primary = Lime, onPrimary = Ink, background = Ink, surface = Ink,
    secondary=Lime, tertiary=Lime, surfaceVariant=Color(0xFF292826), primaryContainer=Color(0xFF503010),
    onBackground = Paper, onSurface = Paper, onSurfaceVariant = Muted
)

internal fun two(n: Int) = n.toString().padStart(2, '0')
internal fun meters(m: Double) = String.format(Locale.US, "%.2f m", m)
internal fun clock(ms: Long) = String.format(Locale.US, "%02d:%02d", ms / 60000, ms / 1000 % 60)
internal fun seconds(ms: Long) = String.format(Locale.US, "%.1fs", ms / 1000.0)
internal fun title(name: String) = name.substringAfter("·").trim()
internal fun still(index: Int) = when (index) {
    1 -> R.drawable.cafe_riya
    2 -> R.drawable.cafe_kabir
    else -> R.drawable.cafe_master
}

// Small single-weight symbols keep the same silhouette on all supported Android versions.
internal enum class Glyph(val data: String, val filled: Boolean = false) {
    Home("M3 10L12 3L21 10V21H15V14H9V21H3Z"),
    Light("M12 2V4M12 20V22M2 12H4M20 12H22M5 5L6 6M18 18L19 19M5 19L6 18M18 6L19 5M17 12A5 5 0 1 1 7 12A5 5 0 1 1 17 12"),
    Planner("M4 4H20V20H4ZM8 9H16M8 13H16M8 17H12"),
    Launch("M5 19L19 5M6 5H19V18"),
    Gallery("M4 3H20Q22 3 22 5V19Q22 21 20 21H4Q2 21 2 19V5Q2 3 4 3ZM3 17L9 11L13 15L16 12L21 17M15 7H16"),
    Mark("M8 2H4Q2 2 2 4V8 M16 2H20Q22 2 22 4V8 M2 16V20Q2 22 4 22H8 M22 16V20Q22 22 20 22H16"),
    Play("M6 4Q6 2 8 3L21 11Q22.5 12 21 13L8 21Q6 22 6 20Z", true),
    Stop("M5 3H19Q21 3 21 5V19Q21 21 19 21H5Q3 21 3 19V5Q3 3 5 3Z", true),
    Slate("M3 10H21V19Q21 21 19 21H5Q3 21 3 19ZM3 10L2 6Q1.8 5 3 4.8L19 1.6Q20 1.4 20.2 2.4L21 6.4L3 10M6 4.2L10 8.6M13 3L17 7.2"),
    Reviews("M2 5Q2 3 4 3H20Q22 3 22 5V19Q22 21 20 21H4Q2 21 2 19ZM7 16V12M12 16V7M17 16V10"),
    Grid("M4 3H20Q21 3 21 4V20Q21 21 20 21H4Q3 21 3 20V4Q3 3 4 3ZM9 3V21M15 3V21M3 9H21M3 15H21"),
    Settings("M3 6H7M11 6H21M3 18H13M17 18H21M11 6A2 2 0 1 1 7 6A2 2 0 1 1 11 6M17 18A2 2 0 1 1 13 18A2 2 0 1 1 17 18"),
    Close("M5 5L19 19M5 19L19 5"),
    Back("M20 12H4M11 5L4 12L11 19"),
    Next("M9 5L16 12L9 19"),
    Down("M5 9L12 16L19 9"),
    Check("M4 12L9 17L20 6"),
    Camera("M2 7Q2 5 4 5H14Q16 5 16 7V17Q16 19 14 19H4Q2 19 2 17ZM16 10L22 6V18L16 14"),
    Lock("M5 10H19Q20 10 20 11V20Q20 21 19 21H5Q4 21 4 20V11Q4 10 5 10ZM7 10V7A5 5 0 0 1 17 7V10M12 14V17"),
    FlipCamera("M3 9A9 9 0 0 1 20 8M20 3V8H15M21 15A9 9 0 0 1 4 16M4 21V16H9M9 10H15V14H9Z"),
    Retry("M3 10A9 9 0 1 1 5 18M3 4V10H9"),
    Expand("M14 4H20V10M20 4L14 10M10 20H4V14M4 20L10 14"),
    Info("M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12M12 11V17M12 7V7.4"),
    Alert("M12 4V14M12 19V20");
    val path by lazy { PathParser().parsePathString(data).toPath() }
}

@Composable
internal fun Symbol(icon: Glyph, size: Dp = 23.dp, color: Color = Paper) {
    Canvas(Modifier.size(size)) {
        scale(this.size.width / 24, pivot = Offset.Zero) {
            drawPath(icon.path, color, style = if (icon.filled) Fill else
                Stroke(if (icon == Glyph.Mark) 2.6f else 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (icon == Glyph.Mark) drawCircle(color, 5f, Offset(12f, 12f))
        }
    }
}

@Composable
internal fun Label(text: String, color: Color = Muted, size: Int = 11) {
    Text(text.uppercase(Locale.US), color = color, fontSize = size.sp, fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun Body(text: String, color: Color = Muted) {
    Text(text, color = color, fontSize = 14.sp, lineHeight = 20.sp)
}

@Composable
internal fun Dot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).background(color, CircleShape))
}

@Composable
internal fun TimeLabel(value: String, color: Color = Paper) {
    Text(value, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium,
        fontSize = 13.sp, maxLines = 1)
}

private data class Backdrop(val frost: ImageBitmap, val size: IntSize, val live: Boolean)
private val LocalBackdrop = compositionLocalOf<Backdrop?> { null }

private fun DrawScope.photo(image: ImageBitmap, screen: IntSize, fill: Boolean) {
    val width = screen.width
    val height = screen.height
    val side = if (fill) maxOf(width, height) else maxOf(width, minOf(height, (width * 1.4f).roundToInt()))
    val top = (.42f * height - .375f * side).roundToInt().coerceIn(
        minOf(0, height - side), maxOf(0, height - side)
    )
    drawImage(image, dstOffset = IntOffset((width - side) / 2, top),
        dstSize = IntSize(side, side), filterQuality = FilterQuality.Low)
}

@Composable
internal fun StudioTheme(imageId: Int?, camera: ImageBitmap?, reverseDemo: Boolean = false, content: @Composable () -> Unit) {
    var screen by remember { mutableStateOf(IntSize.Zero) }
    val resources = androidx.compose.ui.platform.LocalResources.current
    val preferences = LocalContext.current.getSharedPreferences("creative", 0)
    var contrast by remember { mutableStateOf(preferences.getBoolean("contrast", false)) }
    DisposableEffect(preferences) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
            if (key == "contrast") contrast = p.getBoolean(key, false)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var frameImage by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(imageId) {
        frameImage = imageId?.let {
            withContext(Dispatchers.IO) { BitmapFactory.decodeResource(resources, it).asImageBitmap() }
        }
    }
    val image = if (imageId == null) null else frameImage
    // Reuse one low-resolution version of each still instead of blurring individual panels.
    val frost = remember(image) {
        image?.let {
            val source = it.asAndroidBitmap()
            val small = Bitmap.createScaledBitmap(source, 96, 96, true)
            Bitmap.createScaledBitmap(small, 18, 18, true).asImageBitmap()
        }
    }
    MaterialTheme(colorScheme = FrostPalette) {
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { entered=true }
        val reveal by androidx.compose.animation.core.animateFloatAsState(if(entered) 1f else 0f,tween(220),label="Open studio")
        Box(Modifier.fillMaxSize().graphicsLayer { alpha=.68f+.32f*reveal;translationY=(1f-reveal)*12.dp.toPx() }.onSizeChanged { screen = it }) {
            if (image != null && frost != null) {
                Crossfade(image to frost, animationSpec = tween(340), label = "Shot dissolve") { (frame, blur) ->
                    // A cut to a mirrored still illustrates the screen-direction change in rehearsal.
                    Canvas(Modifier.fillMaxSize().graphicsLayer { scaleX = if (reverseDemo) -1f else 1f }) {
                        val bounds = IntSize(size.width.toInt(), size.height.toInt())
                        photo(blur, bounds, true)
                        // Fade the top and bottom of the square still into the extended backdrop.
                        val side = maxOf(size.width, minOf(size.height, size.width * 1.4f))
                        if (side >= size.height) {
                            photo(frame, bounds, false)
                        } else {
                            val top = (.42f * size.height - .375f * side).coerceIn(0f, size.height - side)
                            val fade = side * .15f
                            drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), Paint())
                            photo(frame, bounds, false)
                            drawRect(Brush.verticalGradient(
                                0f to Color.Transparent, fade / side to Color.Black,
                                1f - fade / side to Color.Black, 1f to Color.Transparent,
                                startY = top, endY = top + side
                            ), blendMode = BlendMode.DstIn)
                            drawContext.canvas.restore()
                        }
                        drawRect(Brush.verticalGradient(
                            0f to Ink.copy(.80f), .18f to Ink.copy(.34f),
                            .34f to Color.Transparent, .54f to Color.Transparent,
                            .75f to Ink.copy(.72f), 1f to Ink.copy(.94f)
                        ))
                    }
                }
            } else {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0f to Color.Black.copy(.60f), .30f to Color.Transparent,
                    .56f to Color.Transparent, 1f to Color.Black.copy(.74f)
                )))
            }
            if (contrast && image != null) Box(Modifier.fillMaxSize().background(Ink.copy(.55f)))
            val backdrop = (frost ?: camera)?.let { Backdrop(it, screen, image == null) }
            CompositionLocalProvider(LocalBackdrop provides backdrop) {
                content()
            }
        }
    }
}

@Composable
internal fun Modifier.glass(radius: Dp = 22.dp, dense: Boolean = false): Modifier {
    val source = LocalBackdrop.current
    val origin = remember { mutableStateOf(Offset.Zero) }
    val shape = RoundedCornerShape(radius)
    return clip(shape)
        .onGloballyPositioned { if (source != null) origin.value = it.positionInRoot() }
        .drawWithCache {
            val veil = Brush.linearGradient(
                listOf(Color(0xFFFFE7C7).copy(.15f), Color.White.copy(.025f), Lime.copy(.04f))
            )
            onDrawBehind {
                if (source != null && source.size != IntSize.Zero) {
                    translate(-origin.value.x, -origin.value.y) {
                        if (source.live) drawImage(source.frost, dstSize = source.size)
                        else photo(source.frost, source.size, true)
                    }
                }
                drawRect(Ink.copy(if (dense) .93f else .72f))
                drawRect(veil)
            }
        }
        .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(.20f), Color.White.copy(.065f),
            Color.White.copy(.12f))), shape)
}

@Composable
internal fun RoundAction(icon: Glyph, name: String, active: Boolean = false,
                         onClick: () -> Unit) {
    Box(Modifier.size(48.dp).glass(24.dp).semantics { contentDescription = name }
        .clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Symbol(icon, 21.dp, if (active) Lime else Paper)
    }
}

@Composable
internal fun Action(text: String, icon: Glyph? = null, primary: Boolean = true,
                    enabled: Boolean = true, onClick: () -> Unit) {
    val color = if (!enabled) Muted else if (primary) Ink else Paper
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(18.dp))
        .background(if (enabled && primary) Lime else Color.White.copy(if(enabled) .095f else .045f))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally)) {
        if (icon != null) Symbol(icon, 19.dp, color)
        Text(text, color = color, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}
