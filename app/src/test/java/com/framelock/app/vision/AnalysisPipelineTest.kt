package com.framelock.app.vision

import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import com.framelock.app.ar.imageRotationDegrees
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisPipelineTest {
    private fun frame(timestamp: Long) = CameraAnalysisFrame(
        timestampNs = timestamp,
        imageWidth = 2,
        imageHeight = 2,
        rotationDegrees = 0,
        camera = null,
        intrinsics = null,
        pose = CameraPose(timestamp / 1_000_000, 0.0, 0.0, 0.0, TrackingState.TRACKING),
        trackingState = TrackingState.TRACKING,
        image = GrayAnalysisImage(2, 2, byteArrayOf(1, 2, 3, 4))
    )

    @Test
    fun `newest queued frame replaces stale work without blocking producer`() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val results = CopyOnWriteArrayList<Long>()
        val pipeline = LatestFrameAnalysisPipeline<Long>({ input ->
            if (input.timestampNs == 1L) {
                entered.countDown()
                check(release.await(2, TimeUnit.SECONDS))
            }
            input.timestampNs
        }) { _, result -> results += result }
        try {
            pipeline.start()
            assertTrue(pipeline.offer(frame(1)))
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            assertTrue(pipeline.offer(frame(2)))
            assertTrue(pipeline.offer(frame(3)))
            release.countDown()
            assertTrue(waitUntil { results.size == 2 })
            assertEquals(listOf(1L, 3L), results.toList())
            assertEquals(1L, pipeline.stats().dropped)
        } finally {
            release.countDown()
            pipeline.close()
        }
    }

    @Test
    fun `stop discards queued frames and suppresses stale in flight results`() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val results = CopyOnWriteArrayList<Long>()
        val pipeline = LatestFrameAnalysisPipeline<Long>({ input ->
            if (input.timestampNs == 1L) {
                entered.countDown()
                check(release.await(2, TimeUnit.SECONDS))
            }
            input.timestampNs
        }) { _, result -> results += result }
        try {
            pipeline.start()
            pipeline.offer(frame(1))
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            pipeline.offer(frame(2))
            pipeline.stop()
            release.countDown()
            assertTrue(waitUntil { pipeline.stats().processed == 1L })
            assertTrue(results.isEmpty())
            assertFalse(pipeline.offer(frame(3)))

            pipeline.start()
            assertTrue(pipeline.offer(frame(4)))
            assertTrue(waitUntil { results == listOf(4L) })
        } finally {
            release.countDown()
            pipeline.close()
        }
    }

    @Test
    fun `replaced and processed camera image leases are always released`() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val closed = AtomicInteger()
        fun leasedFrame(timestamp: Long) = frame(timestamp).copy(
            image = null,
            deferredImage = object : DeferredAnalysisImage {
                override fun copyGray() = GrayAnalysisImage(1, 1, byteArrayOf(timestamp.toByte()))
                override fun close() { closed.incrementAndGet() }
            }
        )
        val pipeline = LatestFrameAnalysisPipeline<Long>({ input ->
            if (input.timestampNs == 1L) {
                entered.countDown()
                check(release.await(2, TimeUnit.SECONDS))
            }
            input.image!!.pixels.single().toLong()
        })
        try {
            pipeline.start()
            pipeline.offer(leasedFrame(1))
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            pipeline.offer(leasedFrame(2))
            pipeline.offer(leasedFrame(3))
            assertEquals(1, closed.get())
            release.countDown()
            assertTrue(waitUntil { pipeline.stats().processed == 2L && closed.get() == 3 })
        } finally {
            release.countDown()
            pipeline.close()
        }
    }

    private fun waitUntil(condition: () -> Boolean): Boolean {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        while (System.nanoTime() < until) {
            if (condition()) return true
            Thread.sleep(5)
        }
        return condition()
    }
}

class GrayAnalysisImageTest {
    @Test
    fun `sampling respects plane strides and bounds image dimensions`() {
        val input = java.nio.ByteBuffer.wrap(byteArrayOf(
            10, 99, 20, 99, 30, 99,
            99, 99, 99, 99, 99, 99,
            40, 99, 50, 99, 60, 99,
            99, 99, 99, 99, 99, 99
        ))

        val image = sampleGrayPlane(input, width = 3, height = 2, rowStride = 12, pixelStride = 2,
            maxDimension = 2)

        assertEquals(2, image.width)
        assertEquals(1, image.height)
        assertEquals(listOf<Byte>(10, 30), image.pixels.toList())
    }
}

class TimestampMetadataCacheTest {
    @Test
    fun `metadata is matched only by exact timestamp and oldest entries are bounded`() {
        val cache = TimestampMetadataCache<String>(capacity = 2)
        cache.put(10, "first")
        cache.put(20, "second")
        cache.put(30, "third")

        assertEquals(2, cache.size())
        assertEquals(null, cache.take(10))
        assertEquals("second", cache.take(20))
        assertEquals("third", cache.take(30))
        assertEquals(null, cache.take(30))
    }
}

class AnalysisRotationTest {
    @Test
    fun `sensor rotation is mapped into display orientation`() {
        assertEquals(90, imageRotationDegrees(sensorOrientationDegrees = 90, displayRotationDegrees = 0))
        assertEquals(0, imageRotationDegrees(sensorOrientationDegrees = 90, displayRotationDegrees = 90))
        assertEquals(270, imageRotationDegrees(sensorOrientationDegrees = 90, displayRotationDegrees = 180))
    }
}
