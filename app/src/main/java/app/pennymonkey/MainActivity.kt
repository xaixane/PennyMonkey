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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val TABS = listOf(
    "Add" to R.drawable.ic_add, "Dashboard" to R.drawable.ic_budgets, "Activity" to R.drawable.ic_activity,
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
                var tab by rememberSaveable { mutableIntStateOf(0) }
                val view = LocalView.current
                Scaffold(
                    bottomBar = {
                        NavigationBar(containerColor = Bg) {
                            TABS.forEachIndexed { i, (label, icon) ->
                                NavigationBarItem(
                                    selected = tab == i,
                                    onClick = { view.tap(); tab = i },
                                    icon = { Icon(painterResource(icon), contentDescription = null) },
                                    label = { Text(label, maxLines = 1, fontSize = 11.sp) },
                                )
                            }
                        }
                    },
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                        when (tab) {
                            0 -> Column(Modifier.fillMaxSize()) {
                                Title("Add Money")
                                AddForm(store, Modifier.weight(1f).padding(bottom = 8.dp), fillHeight = true)
                            }
                            1 -> DashboardScreen(store) { tab = 4 }
                            2 -> ActivityScreen(store)
                            3 -> CardsScreen(store)
                            else -> SettingsScreen(store)
                        }
                    }
                }
            }
        }
    }
}
