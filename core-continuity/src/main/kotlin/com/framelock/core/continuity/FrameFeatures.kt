package com.framelock.core.continuity

import kotlin.math.*
import kotlin.random.Random

/** Reduced grayscale image with pixel-space sampling. */
class GrayFrame(val width: Int, val height: Int, val pixels: IntArray) {
    init { require(width > 0 && height > 0 && pixels.size == width * height) }
    operator fun get(x: Int, y: Int) = pixels[y * width + x]
}
data class FrameFeature(val x: Double, val y: Double, val bits: LongArray)

/**
 * Lightweight oriented binary patches. Harris-like corner response, spatial suppression,
 * intensity-centroid orientation and multiscale descriptors. No native dependency.
 */
object FrameFeatures {
    private val pairs = Random(8371).let { random ->
        Array(128) { IntArray(4) { random.nextInt(-7, 8) } }
    }

    fun extract(image: GrayFrame): List<FrameFeature> {
        data class Corner(val x: Int, val y: Int, val strength: Double)
        val candidates = ArrayList<Corner>()
        for (y in 18 until image.height - 18 step 2) for (x in 18 until image.width - 18 step 2) {
            var xx = 0.0; var yy = 0.0; var xy = 0.0
            for (j in -2..2) for (i in -2..2) {
                val dx = image[x+i+1,y+j] - image[x+i-1,y+j]
                val dy = image[x+i,y+j+1] - image[x+i,y+j-1]
                xx += dx.toDouble()*dx; yy += dy.toDouble()*dy; xy += dx.toDouble()*dy
            }
            val score = min(xx, yy) - abs(xy)
            if (score > 1400) candidates.add(Corner(x,y,score))
        }
        val selected = ArrayList<Corner>()
        val output = ArrayList<FrameFeature>()
        val normalizer = max(image.width,image.height).toDouble()
        for (corner in candidates.sortedByDescending { it.strength }) {
            val (x,y) = corner
            if (selected.any { abs(it.x-x)<9 && abs(it.y-y)<9 }) continue
            selected.add(corner)
            for (scale in listOf(0.8,1.0,1.25)) {
                var mx = 0.0; var my = 0.0
                for (j in -7..7) for (i in -7..7) {
                    if(i*i+j*j>49) continue
                    val value = image[x+(i*scale).roundToInt(),y+(j*scale).roundToInt()]
                    mx += value*i; my += value*j
                }
                val angle = atan2(my,mx)
                val c = cos(angle)*scale; val s = sin(angle)*scale
                fun pixel(a: Int,b: Int) = image[x+(a*c-b*s).roundToInt(),y+(a*s+b*c).roundToInt()]
                val bits = LongArray(2)
                for ((k,p) in pairs.withIndex()) if(pixel(p[0],p[1]) < pixel(p[2],p[3]))
                    bits[k/64] = bits[k/64] or (1L shl (k%64))
                output.add(FrameFeature((x-image.width/2.0)/normalizer,(y-image.height/2.0)/normalizer,bits))
            }
            if (selected.size >= 160) break
        }
        return output
    }

    private fun distance(a: FrameFeature,b: FrameFeature) =
        java.lang.Long.bitCount(a.bits[0] xor b.bits[0]) + java.lang.Long.bitCount(a.bits[1] xor b.bits[1])

    private data class Match(val a: FrameFeature,val b: FrameFeature)
    private data class Transform(val a: Double,val b: Double,val x: Double,val y: Double) {
        fun residual(m: Match) = hypot(a*m.a.x-b*m.a.y+x-m.b.x, b*m.a.x+a*m.a.y+y-m.b.y)
    }

    fun match(reference: List<FrameFeature>, live: List<FrameFeature>, coverageArea: Double = 1.0): VisualAlignment? {
        if(reference.size < 30 || live.size < 30) return null
        fun nearest(from: FrameFeature, to: List<FrameFeature>): FrameFeature? {
            var best: FrameFeature? = null; var n = 129
            for (f in to) {
                val d = distance(from,f)
                if(d<n) { n=d; best=f }
            }
            val candidate = best ?: return null
            var second = 129
            for (f in to) if(f.x != candidate.x || f.y != candidate.y)
                second = min(second,distance(from,f))
            return candidate.takeIf { n <= 40 && n < second*0.82 }
        }
        val reverseCache = java.util.IdentityHashMap<FrameFeature, FrameFeature?>()
        val matches = reference.mapNotNull { a ->
            val b = nearest(a,live) ?: return@mapNotNull null
            val reverse = (if(reverseCache.containsKey(b)) reverseCache[b]
                else nearest(b,reference).also { reverseCache[b]=it }) ?: return@mapNotNull null
            if(reverse.x == a.x && reverse.y == a.y) Match(a,b) else null
        }.distinctBy { it.a.x to it.a.y }.distinctBy { it.b.x to it.b.y }
        if(matches.size < 10) return null
        fun fit(m: Match,n: Match): Transform? {
            val dx=n.a.x-m.a.x; val dy=n.a.y-m.a.y
            val u=n.b.x-m.b.x; val v=n.b.y-m.b.y
            val norm=dx*dx+dy*dy
            if(norm<0.0025) return null
            val a=(u*dx+v*dy)/norm; val b=(v*dx-u*dy)/norm
            return Transform(a,b,m.b.x-a*m.a.x+b*m.a.y,m.b.y-b*m.a.x-a*m.a.y)
        }
        var best: Transform? = null
        var consensus = emptyList<Match>()
        val random = Random(92)
        repeat(250) {
            val t=fit(matches[random.nextInt(matches.size)],matches[random.nextInt(matches.size)]) ?: return@repeat
            if(hypot(t.a,t.b) !in 0.6..1.6) return@repeat
            val group=matches.filter { t.residual(it)<0.024 }
            if(group.size>consensus.size){ best=t; consensus=group }
        }
        val t=best ?: return null
        if(consensus.size<10) return null
        val coverage=(consensus.maxOf { it.a.x }-consensus.minOf { it.a.x })*
            (consensus.maxOf { it.a.y }-consensus.minOf { it.a.y })
        val cx=consensus.map { it.a.x }.average()
        val cy=consensus.map { it.a.y }.average()
        val xx=consensus.map { (it.a.x-cx).pow(2) }.average()
        val yy=consensus.map { (it.a.y-cy).pow(2) }.average()
        val xy=consensus.map { (it.a.x-cx)*(it.a.y-cy) }.average()
        if(xx*yy-xy*xy < coverageArea*coverageArea*0.00001) return null
        return VisualAlignment(t.x,t.y,hypot(t.a,t.b),atan2(t.b,t.a)*180/PI,matches.size,consensus.size,
            (coverage/coverageArea).coerceIn(0.0,1.0),sqrt(consensus.map { t.residual(it).pow(2) }.average())).takeIf { it.quality }
    }
}
