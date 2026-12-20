package com.framelock.app.ui

import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** Reads the existing lesson using an offline voice, including on phones without ARCore. */
@Composable
internal fun ShotInstructionVoice(shotId: String, steps: List<String>) {
    val context = LocalContext.current
    var requested by remember(shotId) { mutableStateOf(false) }
    var ready by remember(shotId) { mutableStateOf(false) }
    var unavailable by remember(shotId) { mutableStateOf(false) }
    var engine by remember(shotId) { mutableStateOf<TextToSpeech?>(null) }
    val text = steps.joinToString("\n")

    DisposableEffect(context, shotId, requested) {
        if (!requested) return@DisposableEffect onDispose {}
        val handler = Handler(Looper.getMainLooper())
        val lifecycle = (context as? ComponentActivity)?.lifecycle
        var disposed = false
        fun speak(tts: TextToSpeech) {
            if (lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) != false)
                tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,"shot-$shotId")
        }
        val tts = TextToSpeech(context.applicationContext) { status ->
            handler.post {
                if (!disposed) {
                    val active = engine
                    val voice = if (status == TextToSpeech.SUCCESS) runCatching {
                        active?.voices?.firstOrNull { !it.isNetworkConnectionRequired && it.locale.language == "en" }
                    }.getOrNull() else null
                    ready = active != null && voice != null &&
                        runCatching { active.setVoice(voice) == TextToSpeech.SUCCESS }.getOrDefault(false)
                    unavailable = !ready
                    if (ready && active != null) speak(active)
                }
            }
        }
        engine = tts
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) tts.stop()
        }
        lifecycle?.addObserver(observer)
        onDispose {
            disposed = true
            lifecycle?.removeObserver(observer)
            tts.stop()
            tts.shutdown()
        }
    }

    Action("Read shot instructions", Glyph.Play, primary = false,
        enabled = text.isNotBlank() && (!requested || ready)) {
        if (!requested) requested = true
        else engine?.speak(text,TextToSpeech.QUEUE_FLUSH,null,"shot-$shotId")
    }
    if (requested && !ready) Body(if (unavailable) "Install an offline English voice in your phone settings." else "Preparing the offline voice…")
    if (ready) Action("Stop reading", primary = false) { engine?.stop() }
}
