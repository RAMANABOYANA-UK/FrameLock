package com.framelock.app.capture

import android.view.*
import androidx.camera.core.*
import androidx.camera.view.PreviewView
import java.util.concurrent.TimeUnit

internal fun zoomChips(min: Float,max: Float) = listOf(.5f,1f,2f).filter { it in min..max }

@Suppress("ClickableViewAccessibility")
internal fun PreviewView.gestures(camera: Camera, ready: () -> Boolean) {
    val scale = ScaleGestureDetector(context,object: ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val state = camera.cameraInfo.zoomState.value ?: return false
            camera.cameraControl.setZoomRatio((state.zoomRatio*detector.scaleFactor)
                .coerceIn(state.minZoomRatio,state.maxZoomRatio))
            return true
        }
    })
    val taps = GestureDetector(context,object: GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val point = meteringPointFactory.createPoint(e.x,e.y)
            val action = FocusMeteringAction.Builder(point).setAutoCancelDuration(3,TimeUnit.SECONDS).build()
            if (camera.cameraInfo.isFocusMeteringSupported(action)) camera.cameraControl.startFocusAndMetering(action)
            return true
        }
    })
    setOnTouchListener { _,event ->
        if (ready()) {
            scale.onTouchEvent(event)
            taps.onTouchEvent(event)
        }
        true
    }
}
