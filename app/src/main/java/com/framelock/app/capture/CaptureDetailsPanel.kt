package com.framelock.app.capture

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.framelock.app.ui.*

@Composable
internal fun CaptureNoticeBanner(notices: List<CaptureNotice>, details: () -> Unit, dismiss: () -> Unit) {
    val first = notices.firstOrNull { it.severity == Severity.WARNING } ?: notices.firstOrNull() ?: return
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).glass().padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(first.message + if (notices.size > 1) " (+${notices.size - 1})" else "",
            Modifier.weight(1f), color = if (first.severity == Severity.WARNING) Coral else Paper,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        TextButton(onClick = details) { Text("Details", color = Paper) }
        TextButton(onClick = dismiss) { Text("Dismiss", color = Paper) }
    }
}

@Composable
internal fun CaptureDetailsPanel(details: CaptureDetails, close: () -> Unit) {
    val requested = details.requested
    val actual = details.actual
    val unknown = if (actual.tier == Tier.Original) "System camera" else "Unverified"
    fun Boolean?.label(yes: String, no: String) = when (this) { true -> yes; false -> no; null -> unknown }
    fun Tier.label() = if (this == Tier.Original) "Original camera quality" else name
    val videoQuality = actual.videoSize?.let { "${videoQuality(it).label} · $it" }
    val actualRate = actual.fps?.let { if (actual.fpsSampled) "$it fps sampled" else "$it fps reported" } ?: actual.fpsTarget?.let { "$it fps target" }
        ?: "Unverified"
    val rows = listOf(
        Triple("Camera / lens", requested.camera ?: if (requested.tier == Tier.Original) "System camera" else "Auto rear camera", actual.camera ?: unknown),
        Triple("Photo size", requested.photoSize?.toString() ?: "Automatic", actual.photoSize?.toString() ?: unknown),
        Triple("JPEG quality", requested.jpegQuality?.toString() ?: "Automatic", actual.jpegQuality?.let { "$it reported by camera" } ?: unknown),
        Triple("Video quality / fps", "${requested.videoQuality?.label ?: "Automatic"} · ${requested.fps?.let { "$it fps" } ?: "Default fps"}",
            videoQuality?.let { "$it · $actualRate" } ?: unknown),
        Triple("Dynamic range", requested.hdr.label("HDR","SDR"), actual.hdr.label("HDR","SDR")),
        Triple("Stabilization", requested.stabilization.label("On when supported","Off"),actual.stabilization.label("On","Off")),
        Triple("Extension", requested.extension ?: if (requested.tier == Tier.Enhanced) "Automatic" else "None",
            actual.extension ?: if (actual.tier == Tier.Original) unknown else "None"),
        Triple("Audio", requested.audio.label("On","Silent"), actual.audio.label("On","Silent")),
        Triple("Analysis", if (requested.analysis) "On" else "Off", actual.analysis.label("On","Off")),
        Triple("Active tier", requested.tier.label(), actual.tier?.label() ?: "Unavailable")
    )
    Dialog(onDismissRequest = close) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Pane("Capture details") {
                if (actual.tier == Tier.Original) Body("The system camera controls processing and available settings.")
                if (!actual.finalized && actual.tier != Tier.Original) Body("Actual shows the configured stream and available camera reports. Saved media may report different values.")
                for ((label,wanted,used) in rows) {
                    Label(label)
                    Body("Requested  $wanted")
                    Body("Actual  $used", Paper)
                }
                buildCaptureNotices(requested,actual).forEach { Body(it.message, if (it.severity == Severity.WARNING) Coral else Paper) }
                Action("Done", onClick = close)
            }
        }
    }
}
