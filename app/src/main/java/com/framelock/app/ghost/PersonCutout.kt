package com.framelock.app.ghost

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.framelock.app.vision.NativeVision
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter
import java.io.Closeable
import java.nio.ByteOrder

/**
 * Turns a photo crop into an ARGB bitmap whose background is transparent.
 * Needs app/src/main/assets/selfie_multiclass_256x256.tflite. Category 0 is background, so
 * person confidence = 1 - background confidence. Verify this once on the phone.
 * Call from one worker thread only.
 */
internal class PersonCutout(context: Context, model: String = "selfie_multiclass_256x256.tflite") : Closeable {
    private val segmenter = NativeVision.create { ImageSegmenter.createFromOptions(
        context,
        ImageSegmenter.ImageSegmenterOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(model).build())
            .setRunningMode(RunningMode.IMAGE)
            .setOutputConfidenceMasks(true)
            .setOutputCategoryMask(false)
            .build()
    ) }
    private val maskPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }

    fun cut(crop: Bitmap): Bitmap? {
        val input = BitmapImageBuilder(crop).build()
        try {
            val masks=segmenter.segment(input).confidenceMasks().orElse(null) ?: return null
            try {
                if(masks.size!=6) return null
                val background=masks[0]
                val w=background.width
                val h=background.height
                val floats=ByteBufferExtractor.extract(background).order(ByteOrder.nativeOrder()).asFloatBuffer()
                if(w<=0 || h<=0 || floats.remaining()<w*h) return null
                val alpha=IntArray(w*h)
                var visible=0
                for(i in alpha.indices) {
                    val person=1f-floats.get(i)
                    if(!person.isFinite()) return null
                    if(person>.5f) visible++
                    val t=((person-.35f)/.30f).coerceIn(0f,1f)
                    alpha[i]=(t*t*(3f-2f*t)*255f).toInt() shl 24
                }
                if(visible.toFloat()/alpha.size !in .04f.. .97f) return null
                val mask=Bitmap.createBitmap(alpha,w,h,Bitmap.Config.ARGB_8888)
                try {
                    val out=crop.copy(Bitmap.Config.ARGB_8888,true) ?: return null
                    val fitted=if(w==out.width && h==out.height) mask
                        else Bitmap.createScaledBitmap(mask,out.width,out.height,true)
                    try { Canvas(out).drawBitmap(fitted,0f,0f,maskPaint) }
                    finally { if(fitted!==mask) fitted.recycle() }
                    return out
                } finally { mask.recycle() }
            } finally { masks.forEach { it.close() } }
        } finally {
            input.close()
        }
    }

    override fun close() = segmenter.close()
}
