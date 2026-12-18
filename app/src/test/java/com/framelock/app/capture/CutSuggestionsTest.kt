package com.framelock.app.capture

import com.framelock.core.model.ShotLibrary
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CutSuggestionsTest {
    @Test fun samePlannedFramingProducesAdvisoryAndUnknownEvidence() {
        val plan = ShotLibrary["wide"]!!.defaults
        val rows = cutSuggestions(plan, plan)
        assertTrue(rows.any { it.title == "Try changing the framing" })
        assertTrue(rows.any { it.title == "Not verified" })
    }
    @Test fun brightnessEvidenceNeverInventsMissingMeasurements() {
        assertEquals("Appearance not verified", exposureCutSuggestion(null, 0.2).title)
        assertEquals("Visible brightness change", exposureCutSuggestion(0.1, 0.6).title)
        assertEquals("Brightness comparison", exposureCutSuggestion(0.3, 0.35).title)
    }
    @Test fun trimRejectsInvalidIntervals() {
        assertThrows(IllegalArgumentException::class.java) { RoughCut.Clip(File("a.mp4"), 100, 50) }
        assertEquals(100L, RoughCut.Clip(File("a.mp4"), 100, null).startMs)
    }
}
