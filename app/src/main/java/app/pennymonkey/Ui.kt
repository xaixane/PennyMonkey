package app.pennymonkey

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF1C1C1E)
val Raised = Color(0xFF2C2C2E)
val Line = Color(0xFF3A3A3C)
val Ink = Color(0xFFF5F5F7)
val Muted = Color(0xFFA1A1A6)
val In = Color(0xFF30D158)
val Out = Color(0xFFFF6961)
val Corner = RoundedCornerShape(16.dp)

@Composable
fun AppTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Ink, onPrimary = Bg, background = Bg, onBackground = Ink, surface = Bg, onSurface = Ink,
        surfaceVariant = Raised, onSurfaceVariant = Muted, surfaceContainerHigh = Raised, outline = Line,
        secondaryContainer = Raised, onSecondaryContainer = Ink, error = Out,
    ),
    content = content,
)

fun View.tap() { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
fun View.confirm() { performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
fun View.reject() { performHapticFeedback(HapticFeedbackConstants.REJECT) }

/** A selectable chip with a touch target of at least 48dp. */
@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    val view = LocalView.current
    FilterChip(
        selected = on,
        onClick = { view.tap(); onClick() },
        label = { Text(text) },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (on) Ink else Line),
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Ink, selectedLabelColor = Bg, labelColor = Ink),
    )
}

@Composable
fun Title(text: String, action: String? = null, onAction: () -> Unit = {}) {
    val view = LocalView.current
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 24.sp, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = { view.tap(); onAction() }) { Text(action) }
    }
}

/** One ruled row: title and detail on the left, a figure on the right. */
@Composable
fun Entry(title: String, detail: String, figure: String, tone: Color = Ink, onClick: () -> Unit, below: @Composable () -> Unit = {}) {
    val view = LocalView.current
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { view.tap(); onClick() }) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(title, fontSize = 16.sp)
                    if (detail.isNotEmpty()) Text(detail, fontSize = 13.sp, color = Muted)
                }
                Text(figure, fontSize = 16.sp, color = tone)
            }
            below()
        }
        HorizontalDivider(color = Line)
    }
}

/** Figures side by side in one ruled block. */
@Composable
fun Figures(vararg figures: Triple<String, String, Color>) {
    HorizontalDivider(color = Line)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        figures.forEachIndexed { i, (label, value, tone) ->
            if (i > 0) VerticalDivider(color = Line)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(label, fontSize = 12.sp, color = Muted)
                Text(value, fontSize = 18.sp, color = tone)
            }
        }
    }
    HorizontalDivider(color = Line)
}

@Composable
fun Empty(text: String) = Text(text, color = Muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp))
