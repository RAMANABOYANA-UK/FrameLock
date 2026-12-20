package com.framelock.app.capture

import androidx.camera.core.CameraSelector
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager

internal enum class Tier { Enhanced, Standard, Original }

internal fun tier(enhance: Boolean, available: Boolean, failed: Boolean) = when {
    failed -> Tier.Original
    enhance && available -> Tier.Enhanced
    else -> Tier.Standard
}

internal fun ExtensionsManager.modesFor(selector: CameraSelector) =
    listOf(ExtensionMode.AUTO, ExtensionMode.HDR, ExtensionMode.NIGHT).filter {
        runCatching { isExtensionAvailable(selector,it) }.getOrDefault(false)
    }
