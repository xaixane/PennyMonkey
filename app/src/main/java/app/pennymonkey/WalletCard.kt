package app.pennymonkey

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

enum class Bank(val label: String, val logo: Int, val glass: Int?) {
    SBI("SBI", R.drawable.bank_sbi, R.drawable.glass_sbi), HDFC("HDFC", R.drawable.bank_hdfc, R.drawable.glass_hdfc),
    ICICI("ICICI", R.drawable.bank_icici, R.drawable.glass_icici), AXIS("Axis", R.drawable.bank_axis, R.drawable.glass_axis),
    KOTAK("Kotak", R.drawable.bank_kotak, R.drawable.glass_kotak), PNB("PNB", R.drawable.bank_pnb, R.drawable.glass_pnb),
    BOB("Baroda", R.drawable.bank_bob, R.drawable.glass_bob), CANARA("Canara", R.drawable.bank_canara, R.drawable.glass_canara),
    UNION("Union", R.drawable.bank_union, R.drawable.glass_union), INDIAN("Indian Bank", R.drawable.bank_indian, R.drawable.glass_indian),
    INDUSIND("IndusInd", R.drawable.bank_indusind, R.drawable.glass_indusind), IDFC("IDFC First", R.drawable.bank_idfc, R.drawable.glass_idfc),
    // Its lettering is too small to survive as a mark, so the card prints the name
    YES("Yes Bank", R.drawable.bank_yes, null), FEDERAL("Federal", R.drawable.bank_federal, R.drawable.glass_federal);

    companion object { fun of(name: String) = entries.find { it.name == name } }
}

val NETWORKS = listOf("rupay" to "RuPay", "visa" to "Visa", "mastercard" to "Mastercard", "amex" to "Amex")

// The web wallet's palettes, darkest to brightest: metals and warm darks only
private val palettes = listOf(
    longArrayOf(0xFF121214, 0xFF1F1F22, 0xFF333338, 0xFF4A4A50, 0xFF74747C), // graphite
    longArrayOf(0xFF14100C, 0xFF261E17, 0xFF40332A, 0xFF5F4D3C, 0xFF8C7458), // bronze
    longArrayOf(0xFF232326, 0xFF3C3C41, 0xFF5A5A61, 0xFF77777F, 0xFFA1A1A9), // titanium
    longArrayOf(0xFF0B100D, 0xFF17211B, 0xFF27362D, 0xFF3B5043, 0xFF5E7A67), // pine
).map { p -> p.map { Color(it) } }

// The web card's water light, translated from GLSL
private const val WATER = """
uniform float2 size;
uniform float t;
uniform float3 k0; uniform float3 k1; uniform float3 k2; uniform float3 k3; uniform float3 k4;
float h(float2 p){ float3 a=fract(float3(p.x,p.y,p.x)*0.1031); a+=dot(a, a.yzx+33.33); return fract((a.x+a.y)*a.z); }
float n(float2 p){ float2 i=floor(p); float2 f=fract(p); f=f*f*f*(f*(f*6.-15.)+10.);
  return mix(mix(h(i),h(i+float2(1,0)),f.x), mix(h(i+float2(0,1)),h(i+float2(1,1)),f.x), f.y); }
float3 blob(float3 col, float2 p, float2 at, float r, float3 c){ float d=length((p-at)*float2(1.,1./1.3)); return mix(col,c,1.-smoothstep(0.,r,d)); }
half4 main(float2 xy){
  float2 v = xy/size;
  float ar = size.x/size.y;
  float2 p = float2(v.x*ar, v.y);
  float2 q = float2(n(p + float2(t*.11, t*.07)), n(p + float2(5.2 - t*.08, 1.3 + t*.10)));
  float2 r = float2(n(p*1.15 + q*1.4 + float2(t*.09, 9.2)), n(p*1.15 + q*1.4 + float2(8.3, 2.8 - t*.12)));
  float2 w = p + (r - .5)*.7;
  float L = ar*.927 + .375;
  float s = ((w.x - ar*.5)*.927 - (w.y - .5)*.375)/L + .5 + .05*sin(t*.23);
  float3 col = k0;
  col = mix(col, k1, smoothstep(.07,.20,s)); col = mix(col, k2, smoothstep(.20,.33,s));
  col = mix(col, k3, smoothstep(.33,.43,s)); col = mix(col, k4, smoothstep(.43,.59,s));
  col = mix(col, k3, smoothstep(.59,.73,s)); col = mix(col, k2, smoothstep(.73,.83,s));
  col = mix(col, k1, smoothstep(.83,.97,s));
  col = blob(col, w, float2(.02*ar + .10*sin(t*.19), 1.02), 1.05, k0);
  col = blob(col, w, float2(.76*ar + .22*sin(t*.17), .14*cos(t*.21)), .62, k3);
  col = blob(col, w, float2(1.02*ar, .60 + .22*sin(t*.15)), .55, k1);
  col = blob(col, w, float2(.66*ar + .28*sin(t*.13 + 2.), .95 + .12*sin(t*.2)), .60, k4);
  col += (q.x*r.y - .25) * .08;
  float2 a = (p - float2(0., 1.))*float2(.75, 1.25);
  col = mix(col, k0, .75*(1.-smoothstep(.15, 1.05, length(a))));
  col += (h(xy) - .5) / 255.;
  return half4(half3(col), 1.);
}
"""

/** Seconds of light movement, at the web card's speed and every frame. */
@Composable
private fun lightClock(seed: Float): State<Float> = produceState(seed, seed) {
    var last = 0L
    while (true) {
        withFrameMillis { now ->
            if (last != 0L) value += minOf(now - last, 64L) / 1000f * 3f
            last = now
        }
    }
}

@RequiresApi(33)
private fun waterShader(palette: List<Color>): RuntimeShader? = runCatching {
    RuntimeShader(WATER).apply {
        palette.forEachIndexed { i, c -> setFloatUniform("k$i", c.red, c.green, c.blue) }
    }
}.getOrNull()

@Composable
private fun cardLight(palette: List<Color>, seed: Float): Modifier {
    val time = lightClock(seed)
    val shader = remember(palette) { if (Build.VERSION.SDK_INT >= 33) waterShader(palette) else null }
    return if (shader != null && Build.VERSION.SDK_INT >= 33) {
        val brush = remember(shader) { ShaderBrush(shader) }
        Modifier.drawBehind {
            shader.setFloatUniform("size", size.width, size.height)
            shader.setFloatUniform("t", time.value)
            drawRect(brush)
        }
    } else Modifier.drawBehind {
        // Before Android 13: soft pools of the same colours, drifting
        val t = time.value
        drawRect(palette[1])
        fun pool(color: Color, x: Float, y: Float, r: Float) {
            val at = Offset(x * size.width, y * size.height)
            drawRect(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), at, r * size.width))
        }
        pool(palette[4], 0.65f + 0.3f * sin(t * 0.13f), 0.8f + 0.15f * sin(t * 0.2f), 0.7f)
        pool(palette[3], 0.75f + 0.25f * sin(t * 0.17f), 0.15f * cos(t * 0.21f), 0.6f)
        pool(palette[0], 0.05f + 0.12f * sin(t * 0.19f), 1f, 0.9f)
        pool(palette[2], 0.4f + 0.3f * cos(t * 0.15f), 0.3f, 0.5f)
    }
}

/** The web card's white glass: a diagonal sheen inside a bright hairline. */
private fun Modifier.glass(shape: RoundedCornerShape) = this
    .clip(shape)
    .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.1f))))
    .border(0.75.dp, Color.White.copy(alpha = 0.8f), shape)

// Fixed seed, built once: 2px grains tiled across every card
private val noise by lazy {
    val random = java.util.Random(3)
    val pixels = IntArray(256 * 256)
    for (y in 0 until 256 step 2) for (x in 0 until 256 step 2) {
        val v = 128 + (random.nextGaussian() * 45).toInt().coerceIn(-127, 127)
        val c = android.graphics.Color.rgb(v, v, v)
        pixels[y * 256 + x] = c; pixels[y * 256 + x + 1] = c
        pixels[(y + 1) * 256 + x] = c; pixels[(y + 1) * 256 + x + 1] = c
    }
    android.graphics.Bitmap.createBitmap(pixels, 256, 256, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

@Composable
private fun grain(): Modifier {
    val brush = remember { ShaderBrush(ImageShader(noise, TileMode.Repeated, TileMode.Repeated)) }
    return Modifier.drawBehind { drawRect(brush, alpha = 0.42f, blendMode = BlendMode.Overlay) }
}

/** A payment card at its real 1.586:1 proportion. Everything scales with its width. */
@Composable
fun WalletCard(card: Card, modifier: Modifier = Modifier) {
    val palette = palettes[(card.id % palettes.size).toInt()]
    val bank = Bank.of(card.bank)
    BoxWithConstraints(
        modifier.fillMaxWidth().aspectRatio(1.586f).clip(RoundedCornerShape(18.dp))
            .then(cardLight(palette, 4f + card.id * 9))
            .then(grain())
            .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(18.dp))
            .clearAndSetSemantics { contentDescription = "${card.name} card ending ${card.last4}" },
    ) {
        val width = maxWidth
        val mark = bank?.glass
        // The bank's mark again, large and faint, running off the edge
        if (mark != null) Image(
            painterResource(mark), null,
            Modifier.align(Alignment.CenterEnd).offset(x = width * 0.12f).size(width * 0.56f), alpha = 0.09f,
        )
        Column(Modifier.fillMaxSize().padding(width * 0.06f), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (mark != null) Box(
                    Modifier.padding(end = width * 0.025f).size(width * 0.11f).glass(RoundedCornerShape(width * 0.028f))
                        .padding(width * 0.018f),
                ) { Image(painterResource(mark), null, Modifier.fillMaxSize(), alpha = 0.88f) }
                val title = if (bank != null && mark == null && !card.name.contains(bank.label, true)) "${bank.label} ${card.name}" else card.name
                Print(title, width * 0.064f, Modifier.weight(1f))
                Contactless(width * 0.08f)
            }
            Chip(width * 0.14f)
            Print((if (card.network == "amex") "•••• •••••• •" else "•••• •••• •••• ") + card.last4, width * 0.07f)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    if (card.holder.isNotEmpty()) {
                        Print("Card holder", width * 0.036f, alpha = 0.75f)
                        Print(card.holder, width * 0.048f)
                    }
                }
                if (card.expiry.isNotEmpty()) Column(Modifier.padding(end = width * 0.05f)) {
                    Print("Expires", width * 0.036f, alpha = 0.75f)
                    Print(card.expiry, width * 0.048f)
                }
                NetworkMark(card.network, width)
            }
        }
    }
}

/** Card lettering: sized from the card, so it ignores the system font scale like the real thing. */
@Composable
private fun Print(
    text: String, size: Dp, modifier: Modifier = Modifier, alpha: Float = 1f,
    weight: FontWeight = FontWeight.Medium, style: FontStyle = FontStyle.Normal,
) {
    val sp = with(LocalDensity.current) { size.toSp() }
    Text(text, modifier, color = Color.White.copy(alpha = alpha), fontSize = sp, lineHeight = sp * 1.2f,
        fontWeight = weight, fontStyle = style, maxLines = 1)
}

/** The silver contact plate. */
@Composable
private fun Chip(width: Dp) = Canvas(Modifier.size(width, width * 0.75f)) {
    val radius = CornerRadius(size.width * 0.17f)
    drawRoundRect(
        Brush.linearGradient(listOf(Color(0xFFE9E9EC), Color(0xFFAFAFB6), Color(0xFFD6D6DB)), Offset.Zero, Offset(size.width, size.height)),
        cornerRadius = radius,
    )
    val ink = Color.Black.copy(alpha = 0.3f)
    val w = 1.dp.toPx()
    drawLine(ink, Offset(size.width * 0.33f, 0f), Offset(size.width * 0.33f, size.height), w)
    drawLine(ink, Offset(size.width * 0.67f, 0f), Offset(size.width * 0.67f, size.height), w)
    drawLine(ink, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), w)
}

@Composable
private fun Contactless(box: Dp) = Canvas(Modifier.size(box)) {
    for (i in 1..3) {
        val r = size.width * 0.16f * i
        drawArc(
            Color.White, -45f, 90f, useCenter = false,
            topLeft = Offset(size.width * 0.2f - r, size.height / 2 - r), size = Size(r * 2, r * 2),
            style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun NetworkMark(network: String, width: Dp) {
    when (network) {
        "mastercard" -> Canvas(Modifier.size(width * 0.15f, width * 0.097f)) {
            val r = size.height / 2
            drawCircle(Color.White.copy(alpha = 0.3f), r, Offset(r, r))
            drawCircle(Color.White.copy(alpha = 0.6f), r, Offset(size.width - r, r))
        }
        "visa" -> Print("VISA", width * 0.078f, weight = FontWeight.ExtraBold, style = FontStyle.Italic)
        "rupay" -> Print("RuPay", width * 0.066f, weight = FontWeight.Bold, style = FontStyle.Italic)
        "amex" -> Box(
            Modifier.glass(RoundedCornerShape(width * 0.02f))
                .padding(horizontal = width * 0.02f, vertical = width * 0.012f),
        ) { Print("AMEX", width * 0.04f, weight = FontWeight.Bold) }
    }
}
