package com.framelock.app.ui
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.*
import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight

@Composable
internal fun Workspace(title: String, back: () -> Unit, footer: @Composable () -> Unit = {}, body: @Composable ColumnScope.() -> Unit) {
    StudioTheme(null, null) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RoundAction(Glyph.Back, "Back", onClick = back)
                Text(title, color = Paper, fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing=(-.6).sp)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp), content = body)
            footer()
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
internal fun Pane(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().glass(24.dp, true).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            Box(Modifier.size(4.dp,16.dp).background(Lime,androidx.compose.foundation.shape.CircleShape))
            Text(title,color=Paper,fontWeight=FontWeight.SemiBold,fontSize=16.sp,lineHeight=21.sp)
        }
        content()
    }
}

@Composable
internal fun Field(title: String, value: String, change: (String) -> Unit) {
    Label(title)
    val input=rememberTextFieldState(value)
    val onChange by rememberUpdatedState(change)
    LaunchedEffect(value) {
        if(input.text.toString()!=value) input.setTextAndPlaceCursorAtEnd(value)
    }
    LaunchedEffect(input) { snapshotFlow { input.text.toString() }.collect { onChange(it) } }
    BasicTextField(input, Modifier.fillMaxWidth().glass(14.dp).padding(14.dp),
        lineLimits = TextFieldLineLimits.SingleLine, textStyle = TextStyle(color = Paper, fontSize = 16.sp), cursorBrush = SolidColor(Lime))
}

@Composable
internal fun Meter(fraction: Float) {
    Box(Modifier.fillMaxWidth().height(4.dp).background(Muted.copy(.3f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(Lime))
    }
}

internal fun androidx.activity.ComponentActivity.studioDialog(
    title: String, body: @Composable (dismiss: () -> Unit) -> Unit
): androidx.activity.ComponentDialog {
    val window = androidx.activity.ComponentDialog(this, android.R.style.Theme_Material_Dialog_NoActionBar)
    window.window?.setBackgroundDrawableResource(android.R.color.transparent)
    window.setContentView(androidx.compose.ui.platform.ComposeView(this).apply {
        setContent {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Pane(title) { body { window.dismiss() } }
            }
        }
    })
    window.show()
    window.window?.setLayout((resources.displayMetrics.widthPixels * .91f).toInt(), android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    return window
}
