package com.framelock.app.capture

import androidx.compose.foundation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framelock.app.ui.*

@Composable
internal fun CameraControls(mode: Mode, stage: Stage, audio: Boolean, permitted: Boolean, videoReady: Boolean,
                            choose: (Mode) -> Unit, shutter: () -> Unit, settings: () -> Unit, mic: () -> Unit,
                            flipLabel: String?, flip: () -> Unit) {
    val recording = stage == Stage.RECORDING
    val ready = stage == Stage.READY
    val video = mode == Mode.VIDEO
    val window=androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val density=androidx.compose.ui.platform.LocalDensity.current
    if(with(density) { window.height.toDp()<480.dp && window.width.toDp()>=500.dp } && stage!=Stage.CLOSED) {
        Row(Modifier.fillMaxWidth().padding(6.dp).glass(26.dp,true).padding(horizontal=12.dp,vertical=4.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            if(ready) RoundAction(Glyph.Settings,"Camera settings",onClick=settings)
            for(item in Mode.entries) {
                Box(Modifier.weight(1f)) {
                    Action(if(item==Mode.PHOTO) "Photo" else "Video",primary=item==mode,enabled=ready) { choose(item) }
                }
            }
            if(video && ready) Box(Modifier.weight(1f)) {
                Action(if(audio) "Mic on" else "Mic off",primary=false,onClick=mic)
            }
            if(ready && flipLabel!=null) RoundAction(Glyph.FlipCamera,flipLabel,onClick=flip)
            Box(Modifier.weight(1.4f)) {
                Action(when { recording -> "Stop"; video -> "Record"; else -> "Take photo" },
                    if(recording) Glyph.Stop else Glyph.Camera,enabled=recording || ready && (!video || videoReady),onClick=shutter)
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).glass(30.dp,true).padding(horizontal=9.dp,vertical=6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (stage == Stage.CLOSED) {
            Action(if (permitted) "Retry camera" else "Allow camera", Glyph.Camera, onClick = shutter)
            return
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.widthIn(min=46.dp,max=64.dp)) {
                if (ready) RoundAction(Glyph.Settings, "Camera settings", onClick = settings)
            }
            Row(Modifier.glass(26.dp), verticalAlignment = Alignment.CenterVertically) {
                for (item in listOf(Mode.PHOTO, Mode.VIDEO)) {
                    val selected = item == mode
                    Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).background(if (selected) Lime else Ink.copy(.1f))
                        .selectable(selected, enabled = ready, role = Role.RadioButton) { choose(item) }
                        .padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                        Text(if (item == Mode.PHOTO) "Photo" else "Video", fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold, color = if (selected) Ink else Muted)
                    }
                }
            }
            Box(Modifier.widthIn(min=46.dp,max=64.dp), contentAlignment = Alignment.CenterEnd) {
                if (video && ready) Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = mic)
                    .padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                    Text(if (audio) "Mic on" else "Mic off", color = if (audio) Lime else Paper, fontSize = 14.sp)
                }
            }
        }
        val enabled = recording || ready && (!video || videoReady)
        val diameter by animateDpAsState(if (recording) 29.dp else 57.dp, label = "Shutter")
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (ready && flipLabel != null) {
                Column(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    RoundAction(Glyph.FlipCamera, flipLabel, onClick = flip)
                    Text("Flip camera", color = Paper, fontSize = 12.sp)
                }
            }
            Column(Modifier.clip(RoundedCornerShape(20.dp)).clickable(enabled = enabled, role = Role.Button, onClick = shutter)
                .padding(horizontal = 16.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(66.dp).border(2.dp, if (!enabled) Muted else if (recording) Coral else Lime, CircleShape), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(diameter)
                        .background(if (!enabled) Muted else if (video) Coral else Paper,
                            if (recording) RoundedCornerShape(7.dp) else CircleShape))
                }
                Spacer(Modifier.height(4.dp))
                Text(when {
                    recording -> "Stop"
                    !ready -> "Please wait…"
                    video && !videoReady -> "Video unavailable"
                    video -> "Record video"
                    else -> "Take photo"
                }, color = Paper, fontSize = 13.sp)
            }
        }
    }
}
