package com.framelock.app

import android.graphics.Bitmap
import android.hardware.camera2.CameraManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.framelock.app.vision.MediaPipeEyelineAnalyzer
import com.google.ar.core.ArCoreApk
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceSmokeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun cameraCharacteristicsCanBeEnumerated() {
        val manager = context.getSystemService(CameraManager::class.java)
        manager.cameraIdList.forEach { id ->
            assertNotNull(manager.getCameraCharacteristics(id))
        }
    }

    @Test fun arAvailabilityQueryDoesNotRequireTracking() {
        assertNotNull(ArCoreApk.getInstance().checkAvailability(context))
    }

    @Test fun bundledFaceModelHandlesBlankFrame() {
        val bitmap = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        try {
            val analyzer = MediaPipeEyelineAnalyzer(context)
            analyzer.createLandmarker().use { model ->
                assertFalse(analyzer.observe(model, 0L, bitmap).faceDetected)
            }
        } finally {
            bitmap.recycle()
        }
    }
}
