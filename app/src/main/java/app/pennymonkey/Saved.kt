package app.pennymonkey

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import kotlinx.coroutines.delay

// The tick finishes drawing at about this point
private const val TICK_MS = 1200L
private const val CONFIRM_MS = 2200L

/** Full screen: the tick draws itself while cash rains in or flies away. A tap skips it. */
@Composable
fun SavedScreen(amount: Long, isIn: Boolean, detail: String, onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    // Loaded up front so they are ready when the spinner ends
    val tick by rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.anim_tick))

    Dialog(
        onDismissRequest = { done() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        LaunchedEffect(Unit) {
            delay(TICK_MS)
            view.confirm()
            delay(CONFIRM_MS)
            done()
        }
        Box(
            Modifier.fillMaxSize().background(Bg)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close") { done() }
                .semantics { liveRegion = LiveRegionMode.Polite },
            contentAlignment = Alignment.Center,
        ) {
            val ticked by animateLottieCompositionAsState(tick)
            MoneyShower(isIn)
            // Nothing behind the tick or the figures, so the money stays visible
            Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LottieAnimation(tick, { ticked }, Modifier.size(180.dp))
                Text((if (isIn) "+" else "-") + Money.format(amount), fontSize = 44.sp, textAlign = TextAlign.Center)
                Text(detail, fontSize = 14.sp, color = Muted, textAlign = TextAlign.Center)
            }
        }
    }
}
