package com.framelock.app.vision

/** Native ABIs shipped by the existing tasks-vision 0.10.18 artifact. */
internal fun supportsVisionArchitecture(architecture:String):Boolean =
    architecture.lowercase() in setOf("arm64-v8a","arm64","aarch64","armeabi-v7a","armv7l","arm","x86","i386","i686")

internal object NativeVision {
    val architecture: String get() = System.getProperty("os.arch") ?: android.os.Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
    val supported: Boolean get() = supportsVisionArchitecture(architecture)
    val unavailableReason get() = "Landmark analysis unavailable on $architecture"

    fun <T> create(block:()->T):T {
        check(supported) { unavailableReason }
        return try { block() } catch(error:LinkageError) {
            throw IllegalStateException(unavailableReason,error)
        }
    }
}
