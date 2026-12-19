package com.framelock.app.vision

import androidx.compose.runtime.*
import com.framelock.app.ui.*
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class BenchmarkPanel(private val activity: ComponentActivity) {
    private var rate = 2.0
    private var model: Uri? = null
    private var running: Job? = null
    private val videoPicker = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        it.data?.data?.let { uri -> runVideo(uri) }
    }
    private val modelPicker = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        it.data?.data?.let { uri ->
            model = uri
            videoPicker.launch(localFile("video/*"))
        }
    }

    private fun localFile(mime: String) = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        type = mime
    }

    fun show() {
        if(!NativeVision.supported) {
            Toast.makeText(activity,NativeVision.unavailableReason,Toast.LENGTH_LONG).show()
            return
        }
        if (running?.isActive == true) {
            Toast.makeText(activity, "Benchmark running", Toast.LENGTH_SHORT).show()
            return
        }
        val bundled = activity.assets.list("")?.contains("face_landmarker.task") == true
        activity.studioDialog("Eyeline benchmark") { dismiss ->
            var input by remember { mutableStateOf(rate.toString()) }
            Body(if (bundled) "Compare CPU and GPU on a local video." else "First choose a trusted face_landmarker.task, then a local video.")
            Field("Samples per second · 0.1–60", input) { input = it }
            val value = input.replace(',', '.').toDoubleOrNull()
            Action(if (bundled) "Choose video" else "Choose model", enabled = value != null && value in 0.1..60.0) {
                rate = value ?: return@Action
                dismiss()
                if (bundled) videoPicker.launch(localFile("video/*")) else modelPicker.launch(localFile("*/*"))
            }
            Action("Cancel", primary = false, onClick = dismiss)
        }
    }

    private fun runVideo(video: Uri) {
        val dialog = activity.studioDialog("Eyeline benchmark") { dismiss ->
            Body("Running CPU and GPU passes at $rate samples/s…")
            Action("Cancel", primary = false) { running?.cancel(); dismiss() }
        }
        dialog.setOnCancelListener { running?.cancel() }
        running = activity.lifecycleScope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    EyelineBenchmark(activity.applicationContext).run(video, model, rate)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e("EyelineBenchmark", "Analysis failed", error)
                "Benchmark failed — ${error.message ?: error.javaClass.simpleName}"
            }
            dialog.dismiss()
            activity.studioDialog("Eyeline benchmark") { dismiss ->
                Body(message)
                Action("Close", onClick = dismiss)
            }
        }
    }
}
