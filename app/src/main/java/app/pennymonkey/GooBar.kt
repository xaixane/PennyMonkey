package app.pennymonkey

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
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
import kotlin.math.sin

// A little past the target and back, as on the web bar
private val Travel = CubicBezierEasing(0.3f, 0f, 0.2f, 1.12f)

/** The web goo-nav: a capsule whose cradle flows to the chosen tab, swelling on the way. */
@Composable
fun GooBar(items: List<Pair<String, Int>>, selected: Int, onSelect: (Int) -> Unit) {
    val view = LocalView.current
    val at = remember { Animatable(selected.toFloat()) }
    var from by remember { mutableIntStateOf(selected) }
    LaunchedEffect(selected) {
        from = at.value.toInt()
        val distance = abs(selected - at.value)
        at.animateTo(selected.toFloat(), tween((500 + 40 * maxOf(0f, distance - 1)).toInt(), easing = Travel))
    }
    val face = Raised
    val glow = Ink

    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).height(80.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = 34.dp.toPx()
            val depth = 15.dp.toPx()
            val inner = size.width - 24.dp.toPx()
            val centre = (12.dp.toPx() + inner / items.size * (at.value + 0.5f)).coerceIn(radius, size.width - radius)
            // Swells mid-flight: nothing at either end of the journey
            val span = abs(selected - from).toFloat()
            val progress = if (span == 0f) 1f else (abs(at.value - from) / span).coerceIn(0f, 1f)
            val swell = 1f + min(0.3f, 0.12f * span) * sin(progress * Math.PI).toFloat()
            val half = 40.dp.toPx() * swell
            // Near the ends the shoulders narrow, so the cradle stays inside the capsule
            val left = half.coerceAtMost(centre - 8.dp.toPx()).coerceAtLeast(8.dp.toPx())
            val right = half.coerceAtMost(size.width - centre - 8.dp.toPx()).coerceAtLeast(8.dp.toPx())
            val m1 = centre - left + left * 0.55f
            val m2 = centre + right * 0.45f

            val capsule = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius))) }
            val bite = Path().apply {
                moveTo(centre - left, -20f)
                lineTo(centre - left, 0f)
                cubicTo(m1, 0f, m1, depth, centre, depth)
                cubicTo(m2, depth, m2, 0f, centre + right, 0f)
                lineTo(centre + right, -20f)
                close()
            }
            drawPath(Path.combine(PathOperation.Difference, capsule, bite), face)

            val rim = Path().apply {
                moveTo(centre - left, 0f)
                cubicTo(m1, 0f, m1, depth, centre, depth)
                cubicTo(m2, depth, m2, 0f, centre + right, 0f)
            }
            drawPath(
                rim, Brush.horizontalGradient(listOf(glow, glow.copy(alpha = 0.1f)), centre - left, centre + right),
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
                    Icon(
                        painterResource(icon), null, tint = if (on) Ink else Muted,
                        modifier = Modifier.size(24.dp).graphicsLayer { translationY = lift * 3.dp.toPx(); scaleX = 1f + lift * 0.14f; scaleY = 1f + lift * 0.14f },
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
