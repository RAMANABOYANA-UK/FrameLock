package com.framelock.app

import android.widget.LinearLayout
import com.google.ar.core.Session

// The overlay and all capability queries live exclusively in the debug source set.
@Suppress("UNUSED_PARAMETER")
internal class ArCapabilities {
    fun summary() = ""
    fun attach(panel: LinearLayout) = Unit
    fun refresh(session: Session) = Unit
}
