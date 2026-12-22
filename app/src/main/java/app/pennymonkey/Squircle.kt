package app.pennymonkey

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** The one curve for interface movement: eases in and out, without a sluggish start. */
val EaseInOut = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

/** A corner whose curve starts early and tightens smoothly, instead of a quarter circle. */
class Squircle(private val radius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        val r = with(density) { radius.toPx() * 1.4f }.coerceAtMost(minOf(w, h) / 2)
        val k = r * 0.22f
        return Outline.Generic(Path().apply {
            moveTo(r, 0f)
            lineTo(w - r, 0f)
            cubicTo(w - k, 0f, w, k, w, r)
            lineTo(w, h - r)
            cubicTo(w, h - k, w - k, h, w - r, h)
            lineTo(r, h)
            cubicTo(k, h, 0f, h - k, 0f, h - r)
            lineTo(0f, r)
            cubicTo(0f, k, k, 0f, r, 0f)
            close()
        })
    }
}

/** A panel that holds related rows. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = Squircle(24.dp)
    Column(
        modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth()
            .clip(shape).background(Raised).border(1.dp, Line, shape),
        content = content,
    )
}
