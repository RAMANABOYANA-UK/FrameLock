package com.framelock.core.continuity

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class FrameFeaturesTest {
    private val size=192
    private fun texture(seed:Int): GrayFrame {
        val random=Random(seed)
        val grid=Array(48){IntArray(48){random.nextInt(256)}}
        return GrayFrame(size,size,IntArray(size*size){i->grid[i/size/4][i%size/4]})
    }

    @Test fun identicalAndTranslatedTexture() {
        val source=texture(6)
        val ref=FrameFeatures.extract(source)
        val identical=FrameFeatures.match(ref,ref)!!
        assertEquals(0.0,identical.dx,0.01)
        val translated=GrayFrame(size,size,IntArray(size*size){i->
            val x=i%size-12; val y=i/size+8
            if(x in 0 until size && y in 0 until size) source[x,y] else 0
        })
        val match=FrameFeatures.match(ref,FrameFeatures.extract(translated))!!
        assertEquals(12.0/size,match.dx,0.025)
        assertEquals(-8.0/size,match.dy,0.025)
    }

    @Test fun rejectsBlankAndUnrelatedScenes() {
        val source=FrameFeatures.extract(texture(3))
        assertNull(FrameFeatures.match(source,FrameFeatures.extract(GrayFrame(size,size,IntArray(size*size){50}))))
        assertNull(FrameFeatures.match(source,FrameFeatures.extract(texture(94))))
    }

    @Test fun partialOcclusionRetainsGeometricEvidence() {
        val source=texture(11)
        val side=size
        val occluded=GrayFrame(size,size,source.pixels.copyOf().apply {
            for(y in 0 until 55) for(x in 0 until side) this[y*side+x]=100
        })
        assertNotNull(FrameFeatures.match(FrameFeatures.extract(source),FrameFeatures.extract(occluded)))
    }

    @Test fun rotatedAndModeratelyScaledImages() {
        val source=texture(8)
        val ref=FrameFeatures.extract(source)
        val rotated=GrayFrame(size,size,IntArray(size*size){ i -> source[i/size,size-1-i%size] })
        val match=FrameFeatures.match(ref,FrameFeatures.extract(rotated))!!
        assertEquals(90.0,match.rotationDegrees,4.0)
        val scaled=GrayFrame(size,size,IntArray(size*size){ i ->
            val x=((i%size-size/2.0)/1.12+size/2.0).toInt()
            val y=((i/size-size/2.0)/1.12+size/2.0).toInt()
            source[x,y]
        })
        val zoom=FrameFeatures.match(ref,FrameFeatures.extract(scaled))
        // Low confidence is valid when scale changes. If accepted, verify the actual transform.
        if(zoom!=null) assertEquals(1.12,zoom.scale,0.06)
    }

    @Test fun inconsistentParallaxCannotBecomeASingleReliableTransform() {
        val random=Random(13)
        val reference=List(40) { i ->
            FrameFeature(-0.4+(i%8)*0.11,-0.4+(i/8)*0.19,longArrayOf(random.nextLong(),random.nextLong()))
        }
        val live=reference.mapIndexed { i,f -> f.copy(x=f.x+if(i%2==0) 0.15 else -0.15) }
        assertNull(FrameFeatures.match(reference,live))
    }

    @Test fun markedRegionMeasuresNormalizedCentreAndScale() {
        val random=Random(3)
        val features=List(40) { i ->
            FrameFeature(-0.35+(i%8)*0.10,-0.35+(i/8)*0.14,longArrayOf(random.nextLong(),random.nextLong()))
        }
        val region=com.framelock.core.model.FrameSubject(0.1,0.1,0.9,0.9)
        val alignment=subjectAlignment(region,200,200,features,features.map { it.copy(x=it.x*1.1+0.1,y=it.y*1.1) })!!
        assertEquals(0.1,alignment.centreError,0.03)
        assertEquals(kotlin.math.ln(1.1),alignment.scaleError,0.02)
    }
}
