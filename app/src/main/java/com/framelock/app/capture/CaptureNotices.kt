package com.framelock.app.capture

import kotlinx.serialization.Serializable

internal enum class NoticeKind { QUALITY, EXTENSION, AUDIO, TIER, RESOLUTION, STABILIZATION, STORAGE, OTHER }
internal enum class Severity { INFO, WARNING }
internal data class CaptureNotice(val kind: NoticeKind, val message: String, val severity: Severity)

@Serializable
internal data class CaptureSize(val width: Int, val height: Int) {
    val pixels get() = width.toLong() * height
    override fun toString() = "$width × $height"
}

@Serializable
internal enum class VideoQuality(val label: String, val lines: Int) {
    SD("SD",480), HD("720p",720), FHD("1080p",1080), UHD("4K",2160)
}

internal fun videoQuality(size: CaptureSize): VideoQuality =
    VideoQuality.entries.lastOrNull { minOf(size.width,size.height) >= it.lines } ?: VideoQuality.SD

@Serializable
internal data class CaptureRequested(
    val camera: String? = null,
    val tier: Tier = Tier.Standard,
    val extension: String? = null,
    val photoSize: CaptureSize? = null,
    val jpegQuality: Int? = null,
    val videoQuality: VideoQuality? = null,
    val fps: Int? = null,
    val hdr: Boolean? = null,
    val stabilization: Boolean? = null,
    val audio: Boolean? = null,
    val analysis: Boolean = true
)

@Serializable
internal data class CaptureActual(
    val camera: String? = null,
    val tier: Tier? = null,
    val extension: String? = null,
    val photoSize: CaptureSize? = null,
    val jpegQuality: Int? = null,
    val videoSize: CaptureSize? = null,
    val fps: Int? = null,
    val fpsSampled: Boolean = false,
    val fpsTarget: Int? = null,
    val fpsDefault: Boolean = false,
    val hdr: Boolean? = null,
    val stabilization: Boolean? = null,
    val audio: Boolean? = null,
    val analysis: Boolean? = null,
    val thermal: Boolean = false,
    val reduced: Boolean = false,
    val storage: Boolean = false,
    val unavailable: Boolean = false,
    val originalOffered: Boolean = false,
    val finalized: Boolean = false
)

@Serializable
internal data class CaptureDetails(val requested: CaptureRequested, val actual: CaptureActual)

internal fun buildCaptureNotices(requested: CaptureRequested, actual: CaptureActual): List<CaptureNotice> = buildList {
    fun warn(kind: NoticeKind, text: String) = add(CaptureNotice(kind,text,Severity.WARNING))
    fun info(kind: NoticeKind, text: String) = add(CaptureNotice(kind,text,Severity.INFO))

    if (actual.unavailable) warn(NoticeKind.TIER, if (actual.originalOffered)
        "CameraX unavailable · try Original camera quality" else "CameraX unavailable")
    if (actual.tier == Tier.Original && requested.tier != Tier.Original) {
        info(NoticeKind.TIER,"Switched to Original camera quality")
    }
    if (actual.tier == Tier.Standard && requested.tier == Tier.Enhanced)
        warn(NoticeKind.EXTENSION,"Enhanced mode unavailable · using Standard")
    else if (actual.tier == Tier.Enhanced && requested.extension != null && actual.extension != null &&
        requested.extension != actual.extension)
        warn(NoticeKind.EXTENSION,"${requested.extension} unavailable · using ${actual.extension}")
    if (requested.camera != null && actual.camera != null && requested.camera != actual.camera)
        warn(NoticeKind.OTHER,"Camera changed to ${actual.camera}")
    val wanted = requested.videoQuality
    actual.videoSize?.let { size ->
        if (wanted != null && videoQuality(size).lines < wanted.lines)
            warn(NoticeKind.QUALITY,"Using ${videoQuality(size).label} instead of ${wanted.label}")
    }
    if (requested.hdr == true && actual.hdr == false)
        warn(NoticeKind.QUALITY,"HDR unavailable · using SDR")
    val fps = actual.fps ?: actual.fpsTarget
    if (requested.fps != null && fps != null && fps < requested.fps)
        warn(NoticeKind.QUALITY,if (actual.fpsSampled) "Video averaged $fps fps in the sample instead of ${requested.fps}"
            else if (actual.fps != null) "Video reports $fps fps instead of ${requested.fps}"
            else "Using $fps fps target instead of ${requested.fps}")
    else if (requested.fps != null && fps == null && actual.fpsDefault)
        warn(NoticeKind.QUALITY,"${requested.fps} fps unavailable · using default frame rate")
    if (requested.audio == true && actual.audio == false)
        warn(NoticeKind.AUDIO,"Audio unavailable · recording silently")
    if (requested.analysis && actual.analysis == false) {
        if (actual.tier == Tier.Enhanced) info(NoticeKind.OTHER,"Enhanced mode · face guides unavailable")
        else warn(NoticeKind.OTHER,"Frame analysis unavailable")
    }
    if (requested.photoSize != null && actual.photoSize != null && actual.photoSize.pixels < requested.photoSize.pixels)
        warn(NoticeKind.RESOLUTION,"Photo size ${actual.photoSize} instead of ${requested.photoSize}")
    if (requested.jpegQuality != null && actual.jpegQuality != null && actual.jpegQuality < requested.jpegQuality)
        warn(NoticeKind.QUALITY,"JPEG quality ${actual.jpegQuality} instead of ${requested.jpegQuality}")
    if (requested.stabilization == true && actual.stabilization == false)
        warn(NoticeKind.STABILIZATION,"Video stabilization unavailable")
    if (actual.thermal) warn(NoticeKind.OTHER,"Phone is hot · reduced camera settings")
    else if (actual.reduced) warn(NoticeKind.OTHER,"Using reduced camera settings")
    if (actual.storage) warn(NoticeKind.STORAGE,"Storage limit reached · check free space")
}
