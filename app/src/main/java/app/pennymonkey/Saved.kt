package app.pennymonkey

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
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

private const val SAVING_MS = 600L
private const val CONFIRM_MS = 3200L

/** Full screen: a spinner, then the tick with cash raining in or flying away. A tap skips it. */
@Composable
fun SavedScreen(amount: Long, isIn: Boolean, detail: String, onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    var saving by remember { mutableStateOf(true) }
    // Loaded up front so they are ready when the spinner ends
    val tick by rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.anim_tick))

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
        Box(
            Modifier.fillMaxSize().background(Bg)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close") { done() }
                .semantics { liveRegion = LiveRegionMode.Polite },
            contentAlignment = Alignment.Center,
        ) {
            if (saving) {
                CircularProgressIndicator(color = Ink)
            } else {
                val ticked by animateLottieCompositionAsState(tick)
                MoneyShower(isIn)
                Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LottieAnimation(tick, { ticked }, Modifier.size(160.dp))
                    Text((if (isIn) "+" else "-") + Money.format(amount), fontSize = 44.sp, textAlign = TextAlign.Center)
                    Text(detail, fontSize = 14.sp, color = Muted, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
