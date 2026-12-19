package com.framelock.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import com.framelock.app.Take
import com.framelock.app.TakeArchive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
internal fun History(archive: TakeArchive, back: () -> Unit) {
    var selected by remember { mutableStateOf<Take?>(null) }
    val files by produceState<List<java.io.File>?>(null) {
        value = withContext(Dispatchers.IO) { archive.files() }
    }
    BackHandler(selected != null) { selected = null }
    val take = selected
    if (take != null) {
        Review(take, archived = true, latest = false, busy = false, onBack = { selected = null },
            onLive = {}, onKeep = {}, onRetake = {})
        return
    }
    var count by remember { mutableIntStateOf(8) }
    Page("AR history", "Saved on this phone", back) {
        if (files == null) Body("Opening reviews…")
        else if (files.isNullOrEmpty()) Body("Finish a take in AR guide to save your camera path and score here. Photos and videos appear in Gallery.")
        files.orEmpty().take(count).forEach { file ->
            var result by remember(file) { mutableStateOf<Result<Take>?>(null) }
            LaunchedEffect(file) {
                result = withContext(Dispatchers.IO) { runCatching { archive.read(file) } }
            }
            result?.getOrNull()?.let { item ->
                Pane(DateFormat.getDateTimeInstance().format(Date(item.savedAt))) {
                    Body(item.sceneTitle + "  /  " + item.review.shotTitle, Paper)
                    Action(item.review.verdict() + "  ·  " + item.review.scoreText(), Glyph.Reviews, false) { selected = item }
                }
            }
            if (result?.isFailure == true) Body("Couldn’t read this review.")
        }
        if (files.orEmpty().size > count) Action("Older reviews", primary = false) { count += 8 }
    }
}
