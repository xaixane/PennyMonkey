package app.pennymonkey

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val TABS = listOf(
    "Dashboard" to R.drawable.ic_budgets, "Activity" to R.drawable.ic_activity, "Add" to R.drawable.ic_add,
    "Cards" to R.drawable.ic_cards, "Settings" to R.drawable.ic_settings,
)

class MainActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        // Catch up on anything due, and revive the shake listener if the phone killed it
        Recurring.run(this)
        if (ShakeService.isOn(this)) ShakeService.setOn(this, true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        Prefs.load(this)
        val store = Store.get(this)
        setContent {
            AppTheme {
                var tab by rememberSaveable { mutableIntStateOf(2) }
                Scaffold(
                    bottomBar = { GooBar(TABS, tab) { tab = it } },
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                        when (tab) {
                            0 -> DashboardScreen(store) { tab = 4 }
                            1 -> ActivityScreen(store)
                            2 -> Column(Modifier.fillMaxSize()) {
                                Title("Add Money")
                                AddForm(store, Modifier.weight(1f).padding(bottom = 8.dp), fillHeight = true)
                            }
                            3 -> CardsScreen(store)
                            else -> SettingsScreen(store)
                        }
                    }
                }
            }
        }
    }
}
