package app.pennymonkey

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

private const val SAVING_MS = 900L
private const val CONFIRM_MS = 1800L

/** Full screen: a spinner, then the tick draws itself, then it leaves. A tap skips it. */
@Composable
fun SavedScreen(amount: Long, isIn: Boolean, detail: String, onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    var saving by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = { done() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        LaunchedEffect(Unit) {
            delay(SAVING_MS)
            saving = false
            view.confirm()
            delay(CONFIRM_MS)
            done()
        }
        Column(
            Modifier.fillMaxSize().background(Bg)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close") { done() }
                .padding(32.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (saving) {
                Spinner()
                Text(if (isIn) "Saving your credit" else "Saving your debit", fontSize = 17.sp)
            } else {
                val circle = remember { Animatable(0f) }
                val tick = remember { Animatable(0f) }
                val fade = remember { Animatable(0f) }
                LaunchedEffect(Unit) { circle.animateTo(1f, tween(350, easing = LinearOutSlowInEasing)) }
                LaunchedEffect(Unit) { tick.animateTo(1f, tween(350, delayMillis = 200, easing = LinearOutSlowInEasing)) }
                LaunchedEffect(Unit) { fade.animateTo(1f, tween(450)) }

                Tick(circle.value, tick.value)
                Column(Modifier.alpha(fade.value), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text((if (isIn) "+" else "-") + Money.format(amount), fontSize = 44.sp, textAlign = TextAlign.Center)
                    Text(detail, fontSize = 14.sp, color = Muted, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun Spinner() {
    val angle by rememberInfiniteTransition(label = "spinner")
        .animateFloat(0f, 360f, infiniteRepeatable(tween(700, easing = LinearEasing)), label = "angle")
    Canvas(Modifier.size(32.dp)) {
        val width = 3.dp.toPx()
        rotate(angle) {
            drawRect(Line, style = Stroke(width))
            val corner = Path().apply { moveTo(size.width / 2, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height / 2) }
            drawPath(corner, Ink, style = Stroke(width, cap = StrokeCap.Square))
        }
    }
}

/** Drawn on the original's 48 by 48 grid. [circle] and [tick] run from 0 to 1. */
@Composable
private fun Tick(circle: Float, tick: Float) {
    Canvas(Modifier.size(96.dp)) {
        val u = size.width / 48
        val stroke = Stroke(3 * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (circle > 0f) drawArc(In, 0f, 360 * circle, useCenter = false, topLeft = Offset(4 * u, 4 * u), size = Size(40 * u, 40 * u), style = stroke)
        val path = Path().apply { moveTo(15 * u, 25 * u); lineTo(21 * u, 31 * u); lineTo(33 * u, 18 * u) }
        val measure = PathMeasure().apply { setPath(path, false) }
        val drawn = Path()
        measure.getSegment(0f, measure.length * tick, drawn, true)
        if (tick > 0f) drawPath(drawn, In, style = stroke)
    }
}
