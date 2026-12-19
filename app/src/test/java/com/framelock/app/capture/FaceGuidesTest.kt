package com.framelock.app.capture

import org.junit.Assert.*
import org.junit.Test

class FaceGuidesTest {
    private val left = FaceBox(.15f, .2f, .35f, .5f)
    private val right = FaceBox(.65f, .2f, .85f, .5f)

    @Test fun followsEdgesWithoutGuidingOnePersonOutOfView() {
        assertTrue(framingCueFor(listOf(left.copy(left = 0f))).contains("left"))
        assertTrue(framingCueFor(listOf(right.copy(right = 1f))).contains("right"))
        assertTrue(framingCueFor(listOf(left.copy(left = 0f), right.copy(right = 1f))).contains("Widen"))
    }
    @Test fun followsPositionWithoutInventingMissingFaces() {
        val moved = left.copy(left = .20f, right = .40f)
        val tracked = followFaces(listOf(left, right), listOf(right, moved))
        assertEquals(right, tracked.first())
        assertTrue(tracked.last().left in .16f.. .199f)
        assertTrue(followFaces(tracked, emptyList()).isEmpty())
        assertEquals(listOf(left), followFaces(listOf(right), listOf(left)))
    }

    @Test fun twoPeopleAndMissingSubject() {
        assertTrue(framingCueFor(listOf(left, right)).contains("Two shot"))
        assertTrue(framingCueFor(emptyList()).contains("light"))
    }
}
