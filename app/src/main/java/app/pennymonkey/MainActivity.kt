package app.pennymonkey

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource

private val TABS = listOf(
    "Add" to R.drawable.ic_add, "Activity" to R.drawable.ic_activity, "Budgets" to R.drawable.ic_budgets,
    "Cards" to R.drawable.ic_cards, "Quick" to R.drawable.ic_quick,
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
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
                                    label = { Text(label) },
                                )
                            }
                        }
                    },
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                        when (tab) {
                            0 -> Column(Modifier.verticalScroll(rememberScrollState())) {
                                Title("Add Money")
                                AddForm(store)
                            }
                            1 -> ActivityScreen(store)
                            2 -> BudgetsScreen(store)
                            3 -> CardsScreen(store)
                            else -> QuickAccessScreen()
                        }
                    }
                }
            }
        }
    }
}
