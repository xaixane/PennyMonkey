package app.pennymonkey

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val SECONDS = 3.4f

private fun paint(color: Int, stroke: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color
    if (stroke > 0) { style = Paint.Style.STROKE; strokeWidth = stroke }
}

/** A play-money banknote: engraved lines and a rosette, deliberately not a copy of real currency. */
private fun noteBitmap(): Bitmap {
    val bmp = Bitmap.createBitmap(440, 200, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawRoundRect(0f, 0f, 440f, 200f, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, 440f, 200f, intArrayOf(0xFFB9D6B0.toInt(), 0xFFDCE8C9.toInt(), 0xFF8FBF93.toInt()), null, Shader.TileMode.CLAMP)
    })
    val fine = paint(0x552F6B45, 1f)
    for (y in 20..180 step 7) for (x in 20 until 420 step 10) {
        val wave = sin(x * 0.05f + y * 0.2f) * 3f
        c.drawLine(x.toFloat(), y + wave, x + 10f, y + sin((x + 10) * 0.05f + y * 0.2f) * 3f, fine)
    }
    c.drawRoundRect(12f, 12f, 428f, 188f, 6f, 6f, paint(0xFF2F6B45.toInt(), 4f))
    c.drawRoundRect(20f, 20f, 420f, 180f, 4f, 4f, paint(0xFF2F6B45.toInt(), 1.5f))
    for (i in 0 until 24) {
        c.save(); c.rotate(i * 7.5f, 300f, 100f)
        c.drawOval(RectF(238f, 76f, 362f, 124f), paint(0x662F6B45, 1.2f))
        c.restore()
    }
    c.drawCircle(300f, 100f, 34f, paint(0xFFDCE8C9.toInt()))
    val text = paint(0xFF1F4F33.toInt()).apply { typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); textAlign = Paint.Align.CENTER }
    text.textSize = 52f; c.drawText("₹", 300f, 119f, text)
    text.textSize = 72f; c.drawText("500", 108f, 125f, text)
    text.textSize = 28f; c.drawText("500", 388f, 50f, text); c.drawText("500", 54f, 172f, text)
    return bmp
}

/** A struck gold coin, face on. */
private fun coinBitmap(): Bitmap {
    val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    fun gold(x: Float, y: Float, r: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(x, y, r, intArrayOf(0xFFFFF3B0.toInt(), 0xFFF2BF2E.toInt(), 0xFFA8720C.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    }
    c.drawCircle(100f, 100f, 98f, gold(70f, 60f, 170f))
    val tick = paint(0x99704A06.toInt(), 3f)
    for (i in 0 until 72) {
        c.save(); c.rotate(i * 5f, 100f, 100f); c.drawLine(100f, 3f, 100f, 13f, tick); c.restore()
    }
    c.drawCircle(100f, 100f, 78f, paint(0xFF8A5B08.toInt(), 5f))
    c.drawCircle(100f, 100f, 74f, gold(130f, 140f, 150f))
    val text = paint(0).apply { typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); textAlign = Paint.Align.CENTER; textSize = 110f }
    text.color = 0xFFFFF0A8.toInt(); c.drawText("₹", 97f, 135f, text)
    text.color = 0xFF9A6A0A.toInt(); c.drawText("₹", 101f, 139f, text)
    return bmp
}

private class Piece(random: Random, val coin: Boolean) {
    val x = random.nextFloat()
    val delay = random.nextFloat()
    val depth = 0.55f + random.nextFloat() * 0.65f
    val spin = 2f + random.nextFloat() * 4f
    val turn = (random.nextFloat() - 0.5f) * 90f
    val tilt = (random.nextFloat() - 0.5f) * 80f
    val phase = random.nextFloat() * 6.28f
}

private const val COLUMNS = 10

/**
 * Notes that flutter and coins that spin. Money in rains from the top; money out bursts
 * from the middle and flies off the top of the screen.
 */
@Composable
fun MoneyShower(isIn: Boolean, modifier: Modifier = Modifier) {
    val note = remember { noteBitmap() }
    val coin = remember { coinBitmap() }
    val pieces = remember(isIn) {
        val random = Random(if (isIn) 7 else 11)
        List(if (isIn) 46 else 36) { Piece(random, it % 5 < 2) }.sortedBy { it.depth }
    }
    val clock = remember { Animatable(0f) }
    LaunchedEffect(Unit) { clock.animateTo(SECONDS, tween((SECONDS * 1000).toInt(), easing = LinearEasing)) }
    val vertices = remember { FloatArray((COLUMNS + 1) * 4) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }

    androidx.compose.foundation.Canvas(modifier.fillMaxSize()) {
        val now = clock.value
        val unit = size.width / 400f
        drawIntoCanvas { canvas ->
            val c = canvas.nativeCanvas
            for (p in pieces) {
                val t = now - p.delay * if (isIn) 1.3f else 0.7f
                if (t < 0) continue
                val px: Float
                val py: Float
                var scale = p.depth
                if (isIn) {
                    px = p.x * size.width + sin(t * 2.2f + p.phase) * 26f * unit
                    py = -90f * unit + (230f * t + 130f * t * t) * p.depth * unit
                } else {
                    px = size.width / 2 + (p.x - 0.5f) * size.width * 1.5f * t + sin(t * 3f + p.phase) * 14f * unit
                    py = size.height * 0.55f - (260f * t + 330f * t * t) * p.depth * unit
                    scale *= (1f - t * 0.22f).coerceAtLeast(0.35f) // shrinking as it leaves
                }
                if (py > size.height + 120 * unit || py < -140 * unit) continue
                val flip = cos(t * p.spin + p.phase)
                // Faces catch the light as they turn; far pieces sit dimmer
                val light = ((0.55f + 0.45f * abs(flip)) * (0.6f + 0.4f * p.depth).coerceAtMost(1f) * 255).toInt().coerceIn(0, 255)
                paint.colorFilter = LightingColorFilter(android.graphics.Color.rgb(light, light, light), 0)
                c.save()
                c.translate(px, py)
                c.rotate(p.tilt + p.turn * t)
                if (p.coin) {
                    val r = 23f * unit * scale
                    val face = abs(flip).coerceAtLeast(0.08f)
                    // Edge thickness: darker discs behind the face
                    paint.colorFilter = LightingColorFilter(0x8A6A30, 0)
                    val edge = (1f - face) * r * 0.28f
                    for (step in 5 downTo 1) {
                        val dx = edge * step / 5f
                        c.drawBitmap(coin, null, RectF(-r * face + dx, -r, r * face + dx, r), paint)
                    }
                    paint.colorFilter = LightingColorFilter(android.graphics.Color.rgb(light, light, light), 0)
                    c.drawBitmap(coin, null, RectF(-r * face, -r, r * face, r), paint)
                } else {
                    val w = 92f * unit * scale
                    val h = w * note.height / note.width
                    val tall = h * (if (abs(flip) < 0.1f) 0.1f else flip)
                    // A travelling ripple bends the paper
                    for (row in 0..1) for (col in 0..COLUMNS) {
                        val u = col / COLUMNS.toFloat()
                        val i = (row * (COLUMNS + 1) + col) * 2
                        vertices[i] = (u - 0.5f) * w
                        vertices[i + 1] = (row - 0.5f) * tall + sin(u * 5f + t * 7f + p.phase) * h * 0.16f
                    }
                    c.drawBitmapMesh(note, COLUMNS, 1, vertices, 0, null, 0, paint)
                }
                c.restore()
            }
        }
    }
}
