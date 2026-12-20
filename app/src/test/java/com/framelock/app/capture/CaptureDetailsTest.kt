package com.framelock.app.capture

import org.junit.Assert.*
import org.junit.Test

class CaptureDetailsTest {
    private fun notices(request: CaptureRequested, actual: CaptureActual) = buildCaptureNotices(request,actual)
    private fun message(request: CaptureRequested, actual: CaptureActual) = notices(request,actual).single().message

    @Test fun uhdFallsBackTo1080pOnPortraitStream() {
        assertEquals("Using 1080p instead of 4K",message(CaptureRequested(videoQuality = VideoQuality.UHD),
            CaptureActual(videoSize = CaptureSize(1080,1920))))
    }

    @Test fun hdrFallsBackToSdr() {
        assertEquals("HDR unavailable · using SDR",message(CaptureRequested(hdr = true), CaptureActual(hdr = false)))
    }

    @Test fun reportedRateTakesPrecedenceOverTarget() {
        assertEquals("Video reports 30 fps instead of 60",message(CaptureRequested(fps = 60),
            CaptureActual(fps = 30,fpsTarget = 60)))
    }

    @Test fun defaultFpsDoesNotPretendToBeThirty() {
        assertEquals("60 fps unavailable · using default frame rate",message(CaptureRequested(fps = 60),
            CaptureActual(fpsDefault = true)))
    }

    @Test fun extensionFallbackReportsStandardOrDifferentMode() {
        val wanted = CaptureRequested(tier = Tier.Enhanced,extension = "Night")
        assertEquals(NoticeKind.EXTENSION,notices(wanted,CaptureActual(tier = Tier.Standard)).single().kind)
        assertEquals("Night unavailable · using HDR",message(wanted,CaptureActual(tier = Tier.Enhanced,extension = "HDR")))
    }

    @Test fun enhancedAnalysisNoticeIsInformational() {
        val result = notices(CaptureRequested(tier = Tier.Enhanced),CaptureActual(tier = Tier.Enhanced,analysis = false)).single()
        assertEquals(Severity.INFO,result.severity)
        assertTrue(result.message.contains("face guides"))
    }

    @Test fun audioRequestedButFileIsSilent() {
        val wanted = CaptureRequested(audio = true)
        assertEquals(NoticeKind.AUDIO,notices(wanted,CaptureActual(audio = false)).single().kind)
        assertTrue(notices(wanted,CaptureActual()).isEmpty())
    }

    @Test fun resolutionAndJpegQualityAreIndependent() {
        val wanted = CaptureRequested(photoSize = CaptureSize(4000,3000),jpegQuality = 100)
        val actual = CaptureActual(photoSize = CaptureSize(2000,1500),jpegQuality = 90)
        assertEquals(listOf(NoticeKind.RESOLUTION,NoticeKind.QUALITY),notices(wanted,actual).map { it.kind })
    }

    @Test fun unavailableStabilizationIsDisclosed() {
        assertEquals(NoticeKind.STABILIZATION,notices(CaptureRequested(stabilization = true),
            CaptureActual(stabilization = false)).single().kind)
    }

    @Test fun originalOfferAndSuccessfulSwitchAreDistinct() {
        val wanted = CaptureRequested()
        assertTrue(message(wanted,CaptureActual(unavailable = true,originalOffered = true)).contains("try Original"))
        assertEquals("CameraX unavailable",message(wanted,CaptureActual(unavailable = true)))
        assertEquals("Switched to Original camera quality",message(wanted,CaptureActual(tier = Tier.Original)))
        assertTrue(notices(wanted.copy(tier = Tier.Original),CaptureActual(tier = Tier.Original)).isEmpty())
    }

    @Test fun thermalAndStorageEventsAreReported() {
        val reports = notices(CaptureRequested(),CaptureActual(thermal = true,reduced = true,storage = true))
        assertEquals(listOf(NoticeKind.OTHER,NoticeKind.STORAGE),reports.map { it.kind })
    }

    @Test fun intentionalSilenceAndUnknownEvidenceAreQuiet() {
        val wanted = CaptureRequested(camera = "0",fps = 60,hdr = true,audio = false,stabilization = true)
        assertTrue(notices(wanted,CaptureActual(camera = "0",audio = false)).isEmpty())
        assertEquals("Camera changed to 1",message(wanted,CaptureActual(camera = "1")))
    }
}
