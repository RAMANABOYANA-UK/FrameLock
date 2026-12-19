package com.framelock.app.capture

import android.view.TextureView
import android.graphics.Bitmap
import android.graphics.PointF
import android.media.FaceDetector
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.framelock.app.ui.*
import com.framelock.app.vision.MediaPipeEyelineAnalyzer
import kotlinx.coroutines.*

internal data class FaceBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val height get() = bottom - top
    val center get() = (left + right) / 2
}

internal fun framingCueFor(faces: List<FaceBox>): String = when {
    faces.isEmpty() -> "Bring a face into the light"
    faces.any { it.top < .04f } -> "↑  Tilt up for headroom"
    faces.any { it.bottom > .96f } -> "↓  Tilt down slightly"
    faces.minOf { it.left } < .05f && faces.maxOf { it.right } > .95f -> "Widen the frame"
    faces.minOf { it.left } < .05f -> "←  Pan left"
    faces.maxOf { it.right } > .95f -> "Pan right  →"
    faces.size == 2 && faces.minOf { it.height } < .09f -> "Frame both faces a little tighter"
    faces.size == 2 -> "Two shot  ·  Keep both faces in view"
    faces.first().height < .15f -> "Try a medium shot  ·  Frame closer"
    faces.first().height > .64f -> "Close-up  ·  Leave more space"
    faces.first().center < .24f -> "←  Pan left"
    faces.first().center > .76f -> "Pan right  →"
    faces.first().height > .38f -> "Close-up  ·  Hold steady"
    else -> "Portrait  ·  Keep eyes near the upper third"
}

// Match nearby detections across frames without retaining a photo or assigning identities.
internal fun followFaces(previous: List<FaceBox>, detected: List<FaceBox>): List<FaceBox> {
    val remaining = previous.toMutableList()
    return detected.map { now ->
        fun distance(old: FaceBox): Float {
            val x = now.center - old.center
            val y = (now.top + now.bottom - old.top - old.bottom) / 2
            return x * x + y * y
        }
        val old = remaining.minByOrNull(::distance)
        if (old == null || distance(old) > .0225f) now else {
            remaining.remove(old)
            FaceBox(old.left * .25f + now.left * .75f, old.top * .25f + now.top * .75f,
                old.right * .25f + now.right * .75f, old.bottom * .25f + now.bottom * .75f)
        }
    }
}

// Android's built-in CPU detector accepts RGB_565 frames of even width.
internal fun platformBoxes(bitmap: Bitmap): List<FaceBox> {
    val w = bitmap.width.toFloat()
    val h = bitmap.height.toFloat()
    val pixels = bitmap.copy(Bitmap.Config.RGB_565, false) ?: return emptyList()
    return try {
        val faces = arrayOfNulls<FaceDetector.Face>(2)
        FaceDetector(bitmap.width, bitmap.height, 2).findFaces(pixels, faces)
        faces.filterNotNull().filter { it.confidence() >= .45f }.map { face ->
            val eye = PointF()
            face.getMidPoint(eye)
            val d = face.eyesDistance()
            FaceBox((eye.x - d) / w, (eye.y - d) / h, (eye.x + d) / w, (eye.y + 1.45f * d) / h)
        }
    } finally { pixels.recycle() }
}

/** Coordinates come from the displayed texture, including its rotation. Images never enter the recording. */
@Composable
internal fun BoxScope.FaceGuides(preview: TextureView) {
    var boxes by remember { mutableStateOf(emptyList<FaceBox>()) }
    var message by remember { mutableStateOf("Starting face guides…") }
    LaunchedEffect(preview) {
        val analyzer = MediaPipeEyelineAnalyzer(preview.context.applicationContext)
        try {
            withContext(Dispatchers.Default) {
                val model = try {
                    analyzer.createLandmarker()
                } catch (_: LinkageError) { null } catch (_: RuntimeException) { null }
                try {
                    var last = -1L
                    while (isActive) {
                        val pixels = withContext(Dispatchers.Main.immediate) {
                            val time = preview.surfaceTexture?.timestamp
                            if (time == null || time == last || preview.width < 2 || preview.height < 2) null
                            else {
                                last = time
                                val scale = 480f / maxOf(preview.width, preview.height)
                                preview.getBitmap((preview.width * scale).toInt() and -2, (preview.height * scale).toInt())
                            }
                        }
                        if (pixels != null) {
                            val found = try {
                                if (model == null) platformBoxes(pixels) else analyzer.detect(model, pixels).faceLandmarks().filter { it.isNotEmpty() }.map { face ->
                                    FaceBox(face.minOf { it.x() }, face.minOf { it.y() },
                                        face.maxOf { it.x() }, face.maxOf { it.y() })
                                }.sortedBy { it.center }
                            } finally { pixels.recycle() }
                            withContext(Dispatchers.Main.immediate) {
                                boxes = followFaces(boxes, found)
                                message = framingCueFor(found)
                            }
                        } else withContext(Dispatchers.Main.immediate) {
                            boxes = emptyList()
                            message = "Waiting for preview"
                        }
                        delay(180)
                    }
                } finally { model?.close() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (e !is Exception && e !is LinkageError) throw e
            boxes = emptyList()
            message = "Face guides unavailable · Camera still works"
        }
    }
    Canvas(Modifier.matchParentSize().semantics { contentDescription = message }) {
        val w = preview.width.toFloat()
        val h = preview.height.toFloat()
        val dx = (size.width - w) / 2
        val dy = (size.height - h) / 2
        for (face in boxes) {
            val length = minOf(15.dp.toPx(), face.height * h / 4)
            for (x in listOf(-1, 1)) for (y in listOf(-1, 1)) {
                val corner = Offset(dx + w * (if (x < 0) face.left else face.right) + x * 5.dp.toPx(),
                    dy + h * (if (y < 0) face.top else face.bottom) + y * 5.dp.toPx())
                drawLine(Lime, corner, corner - Offset(length * x, 0f), 2.dp.toPx(), StrokeCap.Round)
                drawLine(Lime, corner, corner - Offset(0f, length * y), 2.dp.toPx(), StrokeCap.Round)
            }
        }
    }
    Box(Modifier.align(Alignment.TopCenter).padding(10.dp).glass(18.dp, true).padding(12.dp)) {
        Body(message, Paper)
    }
}
