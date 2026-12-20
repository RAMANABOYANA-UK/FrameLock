package com.framelock.app.ui

import androidx.core.content.edit
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.framelock.app.CameraStatus
import com.framelock.app.LineWarning
import com.framelock.app.ShotSession
import com.framelock.core.continuity.LockResult
import com.framelock.core.model.ScenePlan
import kotlinx.coroutines.launch

internal enum class Panel { ARCHIVE, HOME, FINDER, SHOTS, TAKES, REVIEW, MAP, COACH, TOOLS, RESET, PLAN }

@Composable
internal fun Studio(
    session: ShotSession, archive: com.framelock.app.TakeArchive, saveReview: (com.framelock.app.Take) -> Unit,
    camera: CameraStatus, floorReady: Boolean,
    availability: com.framelock.app.ar.ArAvailability,
    installInProgress: Boolean,
    onInstallAr: () -> Unit,
    frost: ImageBitmap?,
    hint: String?,
    onMode: (Boolean) -> Unit,
    onPlan: (ScenePlan) -> Unit,
    faceTip: String?, checkFaces: Boolean,
    onCheckFaces: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onCapture: (com.framelock.core.model.ShotPlan) -> Unit,
    onPlace: (Float, Float) -> Unit,
    onReset: () -> Unit,
    onTake: (safeRoute: Boolean) -> Unit,
    onHint: (String) -> Unit,
    onCross: () -> Unit
) {
    val state by session.state.collectAsState()
    val demo = session.rehearsal
    val scope = rememberCoroutineScope()
    var grid by rememberSaveable { mutableStateOf(false) }
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("creative", 0)
    var haptics by remember { mutableStateOf(prefs.getBoolean("haptics", true)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
            if (key == "haptics") haptics = p.getBoolean(key, true)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var panel by remember(session) { mutableStateOf(if (demo) Panel.HOME else Panel.FINDER) }
    var reviewIndex by remember(session) { mutableIntStateOf(-1) }
    var previousCount by remember(session) { mutableIntStateOf(state.takes.size) }
    var fromHistory by remember(session) { mutableStateOf(false) }
    var safeRoute by remember { mutableStateOf(false) }

    fun home() {
        if (demo) panel = Panel.HOME else onMode(true)
    }

    fun close() {
        panel = when {
            panel == Panel.ARCHIVE -> Panel.HOME
            panel == Panel.REVIEW && fromHistory -> Panel.TAKES
            panel == Panel.RESET -> Panel.TOOLS
            panel == Panel.PLAN -> Panel.SHOTS
            else -> Panel.FINDER
        }
    }

    fun lock(all: Boolean) {
        when (val result = session.lock(all)) {
            is LockResult.Locked -> {
                close()
                onHint(if (all) "All shots locked to the master side" else "Shot ${two(result.shotNumber)} locked")
            }
            LockResult.TooCloseToLine -> onHint("Move more than 25 cm from the line.")
            LockResult.NeedActors -> onHint("Mark both actors first.")
            LockResult.NoTracking -> onHint("Move slowly until tracking returns.")
            else -> onHint("Stop the take before locking a shot.")
        }
    }

    LaunchedEffect(state.takes.size) {
        if (state.takes.size > previousCount) {
            reviewIndex = state.takes.lastIndex
            fromHistory = false
            panel = Panel.REVIEW
        }
        previousCount = state.takes.size
    }
    LaunchedEffect(state.warning) {
        if (haptics && state.warning == LineWarning.RED) onCross()
    }
    BackHandler(enabled = panel != Panel.HOME) {
        when {
            state.busy -> Unit
            panel != Panel.FINDER -> close()
            state.recording -> onTake(false)
            else -> home()
        }
    }

    val guided = demo && panel == Panel.FINDER && state.recording && !safeRoute
    val image = if (demo && panel == Panel.FINDER) still(state.shot.subject.ordinal) else null
    StudioTheme(image, frost, reverseDemo = guided && state.warning == LineWarning.RED &&
        state.shot.subject == com.framelock.core.model.SubjectFocus.BOTH) {
        Box(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = panel,
                transitionSpec = {
                    val direction = if (targetState == Panel.FINDER) -1 else 1
                    (fadeIn(tween(235)) + slideInVertically(tween(265)) { direction * it / 18 })
                        .togetherWith(fadeOut(tween(145)))
                },
                label = "Studio navigation"
            ) { page ->
                when (page) {
                    Panel.ARCHIVE -> History(archive, ::close)
                    Panel.HOME -> Welcome(
                        history = { panel = Panel.ARCHIVE },
                        watch = {
                            if (demo && state.idle) {
                                session.select(0)
                                session.intentional(false)
                                safeRoute = false
                                panel = Panel.FINDER
                                onTake(false)
                            }
                        },
                        live = { onMode(false) },
                        availability = availability,
                        installInProgress = installInProgress,
                        installAr = onInstallAr,
                        explore = { panel = Panel.SHOTS }
                    )
                    Panel.FINDER -> Finder(
                        state, demo, camera, floorReady, grid, safeRoute, faceTip, ::home, onRetry, onPlace,
                        onPanel = { panel = it },
                        onCapture = { onCapture(state.shot) },
                        onShutter = {
                            when {
                                state.recording || state.hasLock -> onTake(safeRoute)
                                else -> lock(all = state.locked.isEmpty())
                            }
                        }
                    )
                    Panel.PLAN -> Planner(::close) { plan ->
                        onPlan(plan)
                        reviewIndex = -1
                        safeRoute = false
                        panel = Panel.SHOTS
                    }
                    Panel.SHOTS -> ShotList(state, demo, ::close, { panel = Panel.PLAN }) {
                        session.select(it)
                        close()
                    }
                    Panel.TAKES -> Takes(state, demo, ::close) {
                        reviewIndex = it
                        fromHistory = true
                        panel = Panel.REVIEW
                    }
                    Panel.COACH -> ShotCoach(state, demo, checkFaces, onCheckFaces, ::close) {
                        grid = true
                        close()
                    }
                    Panel.MAP -> MapDetail(state, ::close)
                    Panel.TOOLS -> Tools(
                        state, demo, grid, haptics, safeRoute, checkFaces, onCheckFaces, ::close,
                        onGrid = { grid = it }, onHaptics = { prefs.edit { putBoolean("haptics", it) } },
                        onRoute = { safeRoute = it }, onIntentional = session::intentional,
                        onLock = ::lock, onReset = { panel = Panel.RESET }
                    )
                    Panel.RESET -> ConfirmReset(::close) {
                        onReset()
                        panel = Panel.FINDER
                    }
                    Panel.REVIEW -> state.takes.getOrNull(reviewIndex)?.let { take ->
                        val shot = take.review.shotNumber
                        Review(
                            take = take,
                            latest = reviewIndex == state.takes.indexOfLast { it.review.shotNumber == shot },
                            busy = state.busy, onBack = ::close, onLive = { onMode(false) },
                            onKeep = { scope.launch {
                                session.keepIntentional(reviewIndex)
                                if (!demo) session.state.value.takes.getOrNull(reviewIndex)?.let(saveReview)
                            } },
                            onCapture = { state.scene.shots.find { it.shotNumber == shot }?.let(onCapture) },
                            onRetake = { corrected ->
                                session.select(state.scene.shots.indexOfFirst { it.shotNumber == shot })
                                panel = Panel.FINDER
                                if (corrected) {
                                    safeRoute = true
                                    onTake(true)
                                }
                            }
                        )
                    }
                }
            }
            AnimatedVisibility(hint != null, Modifier.align(Alignment.Center),
                enter = fadeIn(), exit = fadeOut()) {
                Box(Modifier.padding(22.dp).glass(18.dp, dense = true).padding(16.dp)) {
                    Text(hint.orEmpty(), color = Paper, textAlign = TextAlign.Center)
                }
            }
            if (state.busy) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(.46f)), contentAlignment = Alignment.Center) {
                    Text("Analyzing take…", color = Paper)
                }
            }
        }
    }
}
