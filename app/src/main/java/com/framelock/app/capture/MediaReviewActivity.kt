package com.framelock.app.capture

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

class MediaReviewActivity : ComponentActivity() {
    companion object {
        fun intent(context: Context, file: File?) = Intent(context, MediaReviewActivity::class.java)
            .putExtra("selected", file?.name)
    }

    private lateinit var viewer: FrameLayout
    private lateinit var title: TextView
    private lateinit var status: TextView
    private lateinit var older: Button
    private lateinit var newer: Button
    private lateinit var play: Button
    private var video: VideoView? = null
    private var files = emptyList<File>()
    private var index = 0
    private var generation = 0

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = cameraRoot()
        title = root.caption("Your captures")
        viewer = FrameLayout(this).apply { setBackgroundColor(com.framelock.app.FrameLockStyle.background) }
        root.addView(viewer, LinearLayout.LayoutParams(-1, 0, 1f))
        val info = root.studioCard()
        info.caption("TAKE REVIEW").setTextColor(com.framelock.app.FrameLockStyle.blue)
        status = info.caption("Saved on this phone")
        val controls = LinearLayout(this)
        root.addView(controls)
        older = controls.control("Previous") { show(index + 1) }
        play = controls.control("Play") {
            video?.let {
                if (it.isPlaying) {
                    it.pause()
                    play.text = "Play"
                } else {
                    it.start()
                    play.text = "Pause"
                }
            }
        }
        newer = controls.control("Next") { show(index - 1) }
        val actions = LinearLayout(this)
        root.addView(actions)
        actions.control("Try again") { finish() }
        actions.studioPrimary("Keep shot") { finish() }
        lifecycleScope.launch {
            files = withContext(Dispatchers.IO) {
                captureFolder().listFiles().orEmpty().filter { it.extension in setOf("jpg", "mp4") }
                    .sortedByDescending { it.name }
            }
            show(files.indexOfFirst { it.name == intent.getStringExtra("selected") }.coerceAtLeast(0))
        }
    }

    private fun show(position: Int) {
        val token = ++generation
        video?.stopPlayback()
        video = null
        viewer.removeAllViews()
        index = position
        older.isEnabled = index < files.lastIndex
        newer.isEnabled = index > 0
        play.visibility = View.GONE
        val file = files.getOrNull(index)
        if (file == null) {
            status.text = "No captures yet. Return to the camera to make your first shot."
            viewer.addView(TextView(this).apply {
                text = "Your film starts here"
                textSize = 24f
                gravity = android.view.Gravity.CENTER
                setTextColor(com.framelock.app.FrameLockStyle.muted)
            }, FrameLayout.LayoutParams(-1, -1))
            return
        }
        val date = DateFormat.getDateTimeInstance().format(Date(file.lastModified()))
        title.text = "${index + 1} / ${files.size}    ·    $date"
        status.text = "Saved on this phone · No coaching feedback was collected."
        if (file.extension == "mp4") {
            val player = VideoView(this)
            video = player
            viewer.addView(player, FrameLayout.LayoutParams(-1, -1, android.view.Gravity.CENTER))
            play.text = "Play"
            player.setOnPreparedListener {
                if (generation == token) {
                    play.visibility = View.VISIBLE
                    status.text = "${it.duration / 1000.0} s  ·  Saved on this phone · No coaching feedback was collected."
                    player.seekTo(1)
                }
            }
            player.setOnCompletionListener { play.text = "Play" }
            player.setOnErrorListener { _, _, _ ->
                status.text = "Cannot play this file on this device"
                play.visibility = View.GONE
                true
            }
            player.setVideoURI(Uri.fromFile(file))
        } else {
            val image = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            viewer.addView(image, FrameLayout.LayoutParams(-1, -1))
            lifecycleScope.launch {
                val bitmap = withContext(Dispatchers.IO) { runCatching { thumbnail(file) }.getOrNull() }
                if (token == generation) {
                    if (bitmap != null) image.setImageBitmap(bitmap) else status.text = "Cannot decode this photo"
                }
            }
        }
    }

    private fun thumbnail(file: File): Bitmap {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, opts)
        opts.inJustDecodeBounds = false
        while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > 2048)
            opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
        val source = checkNotNull(BitmapFactory.decodeFile(file.path, opts))
        val degrees = when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return source
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height,
            Matrix().apply { postRotate(degrees) }, true)
    }

    override fun onPause() {
        video?.pause()
        play.text = "Play"
        super.onPause()
    }

    override fun onDestroy() {
        video?.stopPlayback()
        super.onDestroy()
    }
}
