package app.pennymonkey

import androidx.compose.foundation.border
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.app.Activity
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

class Palette(
    val dark: Boolean, val bg: Color, val raised: Color, val line: Color,
    val ink: Color, val muted: Color, val credit: Color, val debit: Color,
)

private val Dark = Palette(true, Color(0xFF0E0E10), Color(0xFF19191C), Color(0xFF2E2E33), Color(0xFFF5F5F7), Color(0xFFA1A1A6), Color(0xFF30D158), Color(0xFFFF6961))
private val Light = Palette(false, Color(0xFFF0F0F2), Color(0xFFFFFFFF), Color(0xFFDFDFE4), Color(0xFF1D1D1F), Color(0xFF62626A), Color(0xFF1D7A35), Color(0xFFC4001A))
private val LocalPalette = staticCompositionLocalOf { Dark }

val Bg: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.bg
val Raised: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.raised
val Line: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.line
val Ink: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.ink
val Muted: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.muted
val In: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.credit
val Out: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.debit
val Corner = Squircle(18.dp)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = when (Prefs.theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    val p = if (dark) Dark else Light
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val base = if (dark) darkColorScheme() else lightColorScheme()
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(
            colorScheme = base.copy(
                primary = p.ink, onPrimary = p.bg, background = p.bg, onBackground = p.ink, surface = p.bg, onSurface = p.ink,
                surfaceVariant = p.raised, onSurfaceVariant = p.muted, surfaceContainerHigh = p.raised, outline = p.line,
                secondaryContainer = p.raised, onSecondaryContainer = p.ink, error = p.debit,
            ),
        ) {
            // Gives bare Text the right colour, whatever sits above
            CompositionLocalProvider(LocalContentColor provides p.ink, content = content)
        }
    }
}

fun View.tap() { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
fun View.confirm() { performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
fun View.reject() { performHapticFeedback(HapticFeedbackConstants.REJECT) }

class Chrome(val menu: () -> Unit)

/** Set on the main screens only; sheets and dialogs get a plain title. */
val LocalChrome = compositionLocalOf<Chrome?> { null }

/** A selectable chip with a touch target of at least 48dp. */
@Composable
fun Chip(text: String, on: Boolean, leading: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val view = LocalView.current
    FilterChip(
        selected = on,
        onClick = { view.tap(); onClick() },
        label = { Text(text) },
        leadingIcon = leading,
        shape = CircleShape,
        border = BorderStroke(1.dp, if (on) Ink else Line),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Raised, selectedContainerColor = Ink, labelColor = Ink, selectedLabelColor = Bg,
            iconColor = Ink, selectedLeadingIconColor = Bg,
        ),
    )
}

@Composable
fun Title(text: String, action: String? = null, onBack: (() -> Unit)? = null, onAction: () -> Unit = {}) {
    val view = LocalView.current
    val chrome = LocalChrome.current
    val leading = onBack ?: chrome?.menu
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = if (leading == null) 20.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) IconButton(
            onClick = { view.tap(); leading() },
            modifier = Modifier.semantics { contentDescription = if (onBack != null) "Back" else "Menu" },
        ) { Glyph(if (onBack != null) "back" else "menu", 26.dp) }
        Text(text, fontSize = 22.sp, maxLines = 1, modifier = Modifier.weight(1f).padding(start = if (leading == null) 0.dp else 4.dp))
        if (action != null) TextButton(onClick = { view.tap(); onAction() }) { Text(action) }
    }
}

/** A section heading inside a page, with its own action. */
@Composable
fun Section(text: String, action: String? = null, onAction: () -> Unit = {}) {
    val view = LocalView.current
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 17.sp, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = { view.tap(); onAction() }) { Text(action) }
    }
}

/** A row inside a [Group]: icon, title and detail, then a figure or a chevron. */
@Composable
fun Entry(
    title: String, detail: String, figure: String, tone: Color = Ink, icon: String? = null, chevron: Boolean = false,
    onClick: () -> Unit, below: @Composable () -> Unit = {},
) {
    val view = LocalView.current
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { view.tap(); onClick() }.padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Glyph(icon, 24.dp, Modifier.padding(end = 16.dp))
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, fontSize = 16.sp)
                if (detail.isNotEmpty()) Text(detail, fontSize = 13.sp, color = Muted)
            }
            Text(figure, fontSize = 16.sp, color = tone)
            if (chevron) Glyph("next", 20.dp, tint = Muted)
        }
        below()
    }
}

/** Figures side by side, each in its own panel. */
@Composable
fun Figures(vararg figures: Triple<String, String, Color>) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        figures.forEach { (label, value, tone) ->
            val shape = Squircle(20.dp)
            Column(Modifier.weight(1f).fillMaxHeight().background(Raised, shape).border(1.dp, Line, shape).padding(14.dp)) {
                Text(label, fontSize = 12.sp, color = Muted)
                Text(value, fontSize = 17.sp, color = tone)
            }
        }
    }
}

/** Two or three options in one track. */
@Composable
fun Segmented(options: List<Pair<String, String>>, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val view = LocalView.current
    Row(modifier.background(Raised, Corner).padding(4.dp)) {
        options.forEach { (key, label) ->
            Box(
                Modifier.weight(1f).heightIn(min = 40.dp)
                    .background(if (key == value) Bg else Color.Transparent, Squircle(14.dp))
                    .clickable(role = Role.Tab) { view.tap(); onChange(key) },
                contentAlignment = Alignment.Center,
            ) { Text(label, fontSize = 14.sp, color = if (key == value) Ink else Muted) }
        }
    }
}

@Composable
fun Empty(text: String) = Text(text, color = Muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp))
