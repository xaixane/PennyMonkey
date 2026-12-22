package app.pennymonkey

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The sheet that hovers over whatever is on screen. Saving or tapping outside closes it. */
class QuickAddActivity : ComponentActivity() {
    companion object {
        /** Lets the shake listener tell whether the pop-up really appeared. */
        var visible = false
            private set
    }

    override fun onResume() {
        super.onResume()
        visible = true
    }

    override fun onPause() {
        visible = false
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        Prefs.load(this)
        val store = Store.get(this)
        setContent {
            AppTheme {
                Box(
                    Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close") { finish() }
                        .statusBarsPadding(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Surface(
                        color = Bg,
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        // Swallows taps so they do not reach the backdrop
                        modifier = Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, indication = null) {},
                    ) {
                        Column(Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                            Title("Add Money", "Close") { finish() }
                            AddForm(store, onSaved = { finish() })
                        }
                    }
                }
            }
        }
    }
}
