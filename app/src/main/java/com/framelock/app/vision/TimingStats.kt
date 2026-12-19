package com.framelock.app.vision

internal data class TimingStats(val medianMs: Double, val p95Ms: Double)

// Median averages the two central samples. P95 uses nearest rank, including the first inference.
internal fun timingStats(nanos: List<Long>): TimingStats {
    require(nanos.isNotEmpty() && nanos.all { it >= 0 })
    val sorted = nanos.sorted()
    val n = sorted.size
    val median = (sorted[(n - 1) / 2].toDouble() + sorted[n / 2]) / 2_000_000
    return TimingStats(median, sorted[n - 1 - n / 20] / 1_000_000.0)
}
