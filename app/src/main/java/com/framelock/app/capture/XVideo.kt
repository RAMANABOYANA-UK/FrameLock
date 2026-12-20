package com.framelock.app.capture

import android.util.Range
import androidx.camera.core.CameraInfo
import androidx.camera.core.DynamicRange
import androidx.camera.video.*

internal class QualitySettings {
    var hdrAvailable = false
    var fastAvailable = false
    var hdr = false
    var fast = false
    var choice: Quality? = null
    var qualities = emptyList<Quality>()
    var enhanced = true
    var extensions = emptyList<Int>()
    var extension: Int? = null
    var maximum = false
    var maxAvailable = false
    var reduced = false
}

internal fun videoQualityLabel(quality: Quality): String = when (quality) {
    Quality.UHD -> "4K · Ultra HD"
    Quality.FHD -> "1080p · Full HD"
    Quality.HD -> "720p · HD"
    Quality.SD -> "SD · Standard"
    else -> "Automatic quality"
}

internal fun <T> orderedChoices(all: List<T>, selected: T?) =
    if (selected in all) listOfNotNull(selected) + all.filterNot { it == selected } else all

internal fun movie(info: CameraInfo, settings: QualitySettings, safe: Boolean): VideoCapture<Recorder> {
    val caps = Recorder.getVideoCapabilities(info)
    settings.hdrAvailable = DynamicRange.HLG_10_BIT in caps.supportedDynamicRanges
    val range = if (!safe && settings.hdr && settings.hdrAvailable) DynamicRange.HLG_10_BIT else DynamicRange.SDR
    settings.fastAvailable = info.supportedFrameRateRanges.any { it.contains(60) }
    val available = caps.getSupportedQualities(range)
    settings.qualities = listOf(Quality.UHD,Quality.FHD,Quality.HD,Quality.SD).filter { it in available }
    val order = orderedChoices(settings.qualities, if (safe) Quality.HD else settings.choice)
    val recorder = Recorder.Builder()
    if (order.isNotEmpty()) recorder.setQualitySelector(QualitySelector.fromOrderedList(order,
        FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
    val builder = VideoCapture.Builder(recorder.build()).setDynamicRange(range)
    if (!safe && settings.fastAvailable && settings.fast) builder.setTargetFrameRate(Range(60,60))
    if (!safe && caps.isStabilizationSupported) builder.setVideoStabilizationEnabled(true)
    CameraDiagnostics.record("Video target=$order range=$range stabilization=${!safe && caps.isStabilizationSupported}")
    return builder.build()
}
