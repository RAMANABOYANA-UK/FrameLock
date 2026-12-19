package com.framelock.app.capture

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import com.framelock.app.ui.*
import kotlinx.coroutines.*

import java.time.*
import androidx.compose.material3.*

internal data class Coaching(val look:Look,val voice:Boolean,val auto:Boolean)
@Composable
internal fun CoachMenu(previous:Coaching?,photo:Boolean,close:()->Unit,apply:(Coaching?)->Unit) {
    var look by remember { mutableStateOf(previous?.look ?: Look.WORK) }
    var voice by remember { mutableStateOf(previous?.voice==true) }
    var auto by remember { mutableStateOf(false) }
    var coords by remember { mutableStateOf("") }
    var solar by remember { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(close) {
        Column(Modifier.background(Ink,androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).padding(16.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Label("LIVE COACH",Lime)
            Body(android.os.Build.MODEL)
            Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Look.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        pair.forEach { item ->
                            Box(Modifier.weight(1f).background(if(item==look) Lime else Paper.copy(.09f),
                                androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                .clickable { look=item;auto=false }.heightIn(min=48.dp),contentAlignment=Alignment.Center) {
                                Body(item.title,if(item==look) Ink else Paper)
                            }
                        }
                    }
                }
                Body(look.tip,Paper)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Switch(voice,{voice=it},colors=SwitchDefaults.colors(checkedTrackColor=Lime,checkedThumbColor=Ink)); Body("  Voice cues before recording")
                }
                if(photo && look!=Look.PRODUCT) Row(verticalAlignment=Alignment.CenterVertically) {
                    Switch(auto,{auto=it},colors=SwitchDefaults.colors(checkedTrackColor=Lime,checkedThumbColor=Ink)); Body("  Take one photo after 1.5s steady")
                }
                Body("Ask everyone first. Pose tracking runs on this device. The score estimates framing, light and steadiness.")
                Action("Golden hour today",primary=false) { solar=!solar }
                if(solar) {
                    Body("Latitude, longitude in degrees · phone time zone")
                    TextField(coords,{coords=it.take(45)},singleLine=true,placeholder={Text("12.97, 77.59")})
                    Body(remember(coords) { runCatching {
                        val (lat,lon)=coords.split(',').map { it.trim().toDouble() }
                        goldenHours(LocalDate.now(),ZoneId.systemDefault(),lat,lon)
                    }.getOrDefault("Enter both coordinates") },Lime)
                }
            }
            Action(if(auto) "Start & arm one photo" else "Start coaching") { apply(Coaching(look,voice,auto)) }
            Action(if(previous==null) "Cancel" else "Turn off coach",primary=false) { apply(null) }
        }
    }
}
