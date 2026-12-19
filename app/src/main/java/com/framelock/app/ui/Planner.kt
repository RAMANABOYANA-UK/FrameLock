package com.framelock.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import com.framelock.app.AssetShotLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framelock.app.BuildConfig
import com.framelock.app.ScenePlanner
import com.framelock.app.data.OkHttpScriptTransport
import com.framelock.core.continuity.DemoSceneProvider
import com.framelock.core.continuity.ScriptParser
import com.framelock.core.model.*
import kotlinx.coroutines.launch

@Composable
internal fun Planner(onBack: () -> Unit, onSave: (ScenePlan) -> Unit) {
    var name by remember { mutableStateOf("") }
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var script by remember { mutableStateOf("") }
    var shots by remember { mutableStateOf(ScenePlanner.defaultShots()) }
    var error by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<ScenePlan?>(null) }
    var library by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalFocusManager.current
    val valid = name.isNotBlank() && a.isNotBlank() && b.isNotBlank() &&
        !a.trim().equals(b.trim(), true) && shots.isNotEmpty()

    fun accept(plan: ScenePlan?) {
        loading = false
        if (plan == null) {
            error = "Use two speaker names on separate uppercase lines or before a colon. You can also fill in the names manually."
        } else {
            name = plan.title
            a = plan.actorAName
            b = plan.actorBName
            shots = plan.shots
            script = ""
            error = ""
        }
    }
    BackHandler(library || pending != null) {
        library = false
        pending = null
    }
    val selected = pending
    if (selected != null) {
        Page("Use this scene?", "New plan", { pending = null }) {
            Text(selected.title, color = Paper, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Body("${selected.actorAName} & ${selected.actorBName}  ·  ${selected.shots.size} shots")
            Body("This saves your shot list on this phone and clears both sessions, including actor marks and reviews. The original script isn’t stored.")
            Action("Save and open", Glyph.Check) { onSave(selected) }
            Action("Keep editing", primary = false) { pending = null }
        }
    } else if (library) {
        Library({ library = false }) {
            shots = shots + it.defaults.copy(title = it.name, notes = it.howToShoot.joinToString(". "))
            library = false
        }
    } else {
        Page("New scene", "Shot planner", onBack) {
            Body("Plan a two-person dialogue. Add names below or use speaker cues from a script.")
            OutlinedTextField(script, { script = it.take(4000) }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Script (optional)") }, minLines = 2, maxLines = 5,
                placeholder = { Text("RIYA: Wait.\nKABIR: What happened?") })
            if (script.isNotBlank()) {
                Action("Build offline plan", Glyph.Slate, primary = false, enabled = !loading) {
                    keyboard.clearFocus()
                    accept(ScenePlanner.fromScript(script))
                }
                if (BuildConfig.SCRIPT_PROXY_URL.startsWith("https://") && BuildConfig.APP_TOKEN.isNotBlank()) {
                    Body(ScriptParser.PRIVACY_STATEMENT)
                    Action(if (loading) "Planning…" else "Send script for cloud planning", enabled = !loading) {
                        keyboard.clearFocus()
                        val input = script
                        loading = true
                        scope.launch {
                            val result = ScriptParser(OkHttpScriptTransport()).parseScript(input)
                            loading = false
                            if (result.usedFallback) {
                                val local = ScenePlanner.fromScript(input)
                                if (local == null) error = "Cloud planning unavailable. Enter the speaker names to create an offline plan."
                                else {
                                    accept(local)
                                    error = "Cloud planning unavailable. Using your offline script plan."
                                }
                            }
                            else accept(result.scenePlan)
                        }
                    }
                }
            }
            if (error.isNotEmpty()) Body(error, Coral)
            OutlinedTextField(name, { name = it.take(60) }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Scene title") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(a, { a = it.take(32) }, Modifier.weight(1f), label = { Text("Actor A") }, singleLine = true)
                OutlinedTextField(b, { b = it.take(32) }, Modifier.weight(1f), label = { Text("Actor B") }, singleLine = true)
            }
            Label("Shots   /   ${shots.size} of ${ScriptParser.MAX_SHOTS}", Lime)
            Body("Tap a shot to cycle focus between both actors, A and B.")
            shots.forEachIndexed { index, shot ->
                Row(Modifier.fillMaxWidth().glass().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable {
                        val next = SubjectFocus.entries[(shot.subject.ordinal + 1) % SubjectFocus.entries.size]
                        shots = shots.toMutableList().apply { set(index, shot.copy(subject = next)) }
                    }.padding(14.dp)) {
                        Text("${two(index + 1)}   ${title(shot.title)}", fontSize = 16.sp, color = Paper)
                        Body(when (shot.subject) {
                            SubjectFocus.BOTH -> "Both actors"
                            SubjectFocus.ACTOR_A -> a.ifBlank { "Actor A" }
                            SubjectFocus.ACTOR_B -> b.ifBlank { "Actor B" }
                        })
                    }
                    RoundAction(Glyph.Close, "Remove shot ${index + 1}") {
                        shots = shots.filterIndexed { i, _ -> i != index }
                    }
                }
            }
            Action("Add from shot library", Glyph.Slate, primary = false,
                enabled = !loading && shots.size < ScriptParser.MAX_SHOTS) { library = true }
            if (!valid) Body("Enter a title, two distinct names and at least one shot.")
            Action("Review plan", Glyph.Next, enabled = valid && !loading) {
                pending = ScenePlanner.create(name, a, b, shots)
            }
            Action("Restore café demo", primary = false) { pending = DemoSceneProvider.cafeScene() }
        }
    }
}

@Composable
private fun Library(onBack: () -> Unit, add: (ShotType) -> Unit) {
    var filter by remember { mutableStateOf("") }
    val assets = LocalContext.current.assets
    var library by remember { mutableStateOf(emptyList<ShotType>()) }
    LaunchedEffect(assets) {
        library = withContext(Dispatchers.IO) { AssetShotLibrary.load(assets) }
    }
    Page("Shot library", "${library.size} references", onBack) {
        OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(),
            label = { Text("Find a shot or movement") }, singleLine = true)
        val found = library.filter { it.name.contains(filter.trim(), true) || it.category.name.contains(filter.trim(), true) }
        if (library.isEmpty()) Body("Loading references…")
        else if (found.isEmpty()) Body("No matching shots. Try wide, arc or framing.")
        found.forEach { shot ->
            Column(Modifier.fillMaxWidth().glass().clickable { add(shot) }.padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Label(shot.category.name, Lime)
                Text(shot.name, color = Paper, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Body(shot.description)
            }
        }
    }
}
