package com.framelock.app.capture

import org.junit.Assert.*
import org.junit.Test

class CaptureNoticeTest {
    @Test fun successfulAndIntentionalSilentRecordingHaveNoWarning() {
        assertNull(captureNotice(true, true, true))
        assertNull(captureNotice(false, false, true))
    }

    @Test fun fallbackReportsBothUnavailableStreams() {
        val notice = requireNotNull(captureNotice(true, false, false))
        assertTrue(notice.contains("recording silently"))
        assertTrue(notice.contains("Frame analysis unavailable"))
        assertEquals("Frame analysis unavailable", captureNotice(false, false, false))
    }
}
