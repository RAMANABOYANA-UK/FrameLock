package com.framelock.app.capture

import android.os.Build
import android.util.Log

internal object CameraDiagnostics {
    private val events = ArrayDeque<String>()
    @Synchronized fun record(message: String) {
        if (events.size >= 250) events.removeFirst()
        events.addLast(message)
        Log.i("FrameLockCamera", message)
    }
    @Synchronized fun report(): String =
        "Device: ${Build.MANUFACTURER} ${Build.MODEL}\nAndroid: ${Build.VERSION.RELEASE}\n" +
            events.joinToString("\n")
}
