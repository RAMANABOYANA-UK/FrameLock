package com.framelock.app.vision

/** Small exact-timestamp index for pairing asynchronous camera results with analysis images. */
internal class TimestampMetadataCache<T>(private val capacity: Int = 12) {
    private val values = LinkedHashMap<Long, T>()

    init { require(capacity > 0) }

    @Synchronized
    fun put(timestampNs: Long, value: T) {
        values[timestampNs] = value
        while (values.size > capacity) values.remove(values.keys.first())
    }

    @Synchronized
    fun take(timestampNs: Long): T? = values.remove(timestampNs)

    @Synchronized
    fun size(): Int = values.size
}
