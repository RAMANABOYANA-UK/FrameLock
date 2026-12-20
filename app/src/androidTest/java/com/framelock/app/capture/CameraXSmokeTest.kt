package com.framelock.app.capture

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.camera.view.PreviewView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

class CameraXSmokeTest {
    private fun streaming(view: View): Boolean = when(view) {
        is PreviewView -> view.previewStreamState.value==PreviewView.StreamState.STREAMING
        is ViewGroup -> (0 until view.childCount).any { streaming(view.getChildAt(it)) }
        else -> false
    }
    @Test fun previewStreams() {
        val runner=InstrumentationRegistry.getInstrumentation()
        val context=runner.targetContext
        runner.uiAutomation.grantRuntimePermission(context.packageName,android.Manifest.permission.CAMERA)
        val activity=runner.startActivitySync(Intent(context,CaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            repeat(150) {
                var active=false
                runner.runOnMainSync { active=streaming(activity.window.decorView) }
                if(active) return
                Thread.sleep(250)
            }
            error("CameraX preview never streamed")
        } finally { runner.runOnMainSync { activity.finish() } }
    }
}
