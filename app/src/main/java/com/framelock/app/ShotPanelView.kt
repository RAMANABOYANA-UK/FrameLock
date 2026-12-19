package com.framelock.app

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.framelock.app.ui.*
import android.os.SystemClock
import com.framelock.core.model.RuleResult

/** Coalesce frame-rate updates before invalidating Compose. */
internal class ShotPanelView(private val host: android.view.View) {
    private var model by mutableStateOf<ShotPanelModel?>(null)
    private var dark by mutableStateOf(false)
    private var checks by mutableStateOf(emptyList<RuleResult>())
    private var latest = emptyList<RuleResult>()
    private val gate = RefreshGate()
    private val render = Runnable {
        gate.rendered(SystemClock.elapsedRealtime())
        checks = latest
    }

    fun bind(value: ShotPanelModel) { model = value; clearChecks() }
    fun showLight(value: AmbientLight) { dark = value == AmbientLight.DARK }
    fun clearChecks() { host.removeCallbacks(render); checks = emptyList() }
    fun submit(results: List<RuleResult>) {
        latest = results
        host.removeCallbacks(render)
        val delay = gate.delayMs(SystemClock.elapsedRealtime())
        if (delay == 0L) render.run() else host.postDelayed(render, delay)
    }

    @Composable
    fun Content(buttons: TakeButtons, select: (Int) -> Unit) {
        val shot = model ?: return
        var expanded by remember(shot) { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (buttons.previous) RoundAction(Glyph.Back, "Previous shot") { select(-1) }
            Box(Modifier.weight(1f)) {
                Action(shot.title, Glyph.Down, false) { expanded = !expanded }
            }
            if (buttons.next) RoundAction(Glyph.Next, "Next shot") { select(1) }
        }
        if (dark) Body("Too dark for stable tracking", Coral)
        Column(Modifier.heightIn(max = if (expanded) 170.dp else 76.dp).verticalScroll(rememberScrollState())) {
            if (expanded) { Label(shot.badge, Lime); Body(shot.description); Body(shot.steps, Paper) }
            if (checks.isEmpty()) Body(if (shot.live) WAITING else GUIDE_ONLY)
            else if (host.context.experience() != Experience.PRO) Body(guidance(checks, "Follow the shot instructions."), Paper)
            else checks.sortedByDescending { it.ruleId == "shake" }.forEach {
                Label("${ruleName(it.ruleId)} · ${it.verdict}", androidx.compose.ui.graphics.Color(verdictColor(it.verdict)))
                Body(it.reason)
            }
        }
    }
}
