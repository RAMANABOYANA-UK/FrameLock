package com.framelock.app.vision

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.util.Log
import android.widget.EditText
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
        if (running?.isActive == true) {
            Toast.makeText(activity, "Benchmark running", Toast.LENGTH_SHORT).show()
            return
        }
        val bundled = activity.assets.list("")?.contains("face_landmarker.task") == true
        val input = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(rate.toString())
            selectAll()
        }
        AlertDialog.Builder(activity)
            .setTitle("Eyeline benchmark")
            .setMessage("CPU then GPU · Samples per second (0.1–60)\n" +
                if (bundled) "Choose a local recording." else
                    "Choose a trusted face_landmarker.task file first, then a local recording.")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton(if (bundled) "Choose video" else "Choose model") { _, _ ->
                val value = input.text.toString().replace(',', '.').toDoubleOrNull()
                if (value == null || value !in 0.1..60.0) {
                    Toast.makeText(activity, "Enter 0.1–60 samples per second", Toast.LENGTH_LONG).show()
                } else {
                    rate = value
                    if (bundled) videoPicker.launch(localFile("video/*"))
                    else modelPicker.launch(localFile("*/*"))
                }
            }.show()
    }

    private fun runVideo(video: Uri) {
        val dialog = AlertDialog.Builder(activity)
            .setTitle("Eyeline benchmark")
            .setMessage("Running CPU and GPU passes at $rate samples/s…")
            .setNegativeButton("Cancel") { _, _ -> running?.cancel() }
            .setOnCancelListener { running?.cancel() }
            .show()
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
            AlertDialog.Builder(activity).setTitle("Eyeline benchmark")
                .setMessage(message).setPositiveButton("Close", null).show()
        }
    }
}
