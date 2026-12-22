package app.pennymonkey

import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.min

/** The web goo-nav: a capsule whose cradle flows to the chosen tab, swelling on the way. */
@Composable
fun GooBar(items: List<Pair<String, Int>>, selected: Int, onSelect: (Int) -> Unit) {
    val view = LocalView.current
    val at = remember { Animatable(selected.toFloat()) }
    // A spring starts moving at full speed, so the dip leaves with the tap
    LaunchedEffect(selected) { at.animateTo(selected.toFloat(), spring(dampingRatio = 0.78f, stiffness = 700f)) }
    val face = Raised
    val glow = Ink

    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).height(80.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val round = 30.dp.toPx()
            val depth = 15.dp.toPx()
            val edge = 14.dp.toPx() // the tightest a corner gets beside the dip
            val inner = w - 24.dp.toPx()
            val centre = 12.dp.toPx() + inner / items.size * (at.value + 0.5f)
            // Stretches with speed, like something liquid
            val stretch = 1f + min(0.25f, abs(at.velocity) * 0.025f)
            val half = min(40.dp.toPx() * stretch, min(centre, w - centre) - edge).coerceAtLeast(12.dp.toPx())
            val start = centre - half
            val end = centre + half
            // Each top corner tightens as the dip reaches it, so the two never collide
            val left = min(round, start).coerceAtLeast(0f)
            val right = min(round, w - end).coerceAtLeast(0f)

            fun Path.dip() {
                cubicTo(start + half * 0.55f, 0f, start + half * 0.55f, depth, centre, depth)
                cubicTo(centre + half * 0.45f, depth, centre + half * 0.45f, 0f, end, 0f)
            }
            val shape = Path().apply {
                moveTo(0f, left)
                quadraticTo(0f, 0f, left, 0f)
                lineTo(start, 0f)
                dip()
                lineTo(w - right, 0f)
                quadraticTo(w, 0f, w, right)
                lineTo(w, h - round)
                quadraticTo(w, h, w - round, h)
                lineTo(round, h)
                quadraticTo(0f, h, 0f, h - round)
                close()
            }
            drawPath(shape, face)
            val rim = Path().apply { moveTo(start, 0f); dip() }
            drawPath(
                rim, Brush.horizontalGradient(listOf(glow, glow.copy(alpha = 0.1f)), start, end),
                style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            items.forEachIndexed { i, (label, icon) ->
                val on = i == selected
                // The chosen icon settles down into the cradle
                val lift by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 500f), label = "lift")
                Column(
                    Modifier.weight(1f).fillMaxHeight().semantics { this.selected = on }
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { view.tap(); onSelect(i) }
                        .padding(top = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Image(
                        painterResource(icon), null,
                        colorFilter = if (on) null else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }),
                        alpha = if (on) 1f else 0.6f,
                        modifier = Modifier.size(26.dp).graphicsLayer { translationY = lift * 3.dp.toPx(); scaleX = 1f + lift * 0.14f; scaleY = 1f + lift * 0.14f },
                    )
                    Text(label, fontSize = 10.sp, color = if (on) Ink else Muted, maxLines = 1)
                    Box(Modifier.size(4.dp), contentAlignment = Alignment.Center) {
                        val dot = Ink
                        Canvas(Modifier.fillMaxSize()) { drawCircle(dot, size.minDimension / 2 * lift.coerceAtLeast(0f), Offset(size.width / 2, size.height / 2)) }
                    }
                }
            }
        }
    }
}
