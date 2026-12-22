package app.pennymonkey

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch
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
    "Dashboard" to R.drawable.i_chart, "Activity" to R.drawable.i_activity, "Add" to R.drawable.i_add,
    "Cards" to R.drawable.i_card, "Categories" to R.drawable.i_folders,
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
        setContent { AppTheme { Home(store) } }
    }
}

/** The five tabs, the gear and the side menu. Settings covers the tabs while it is open. */
@Composable
private fun Home(store: Store) {
    var tab by rememberSaveable { mutableIntStateOf(2) }
    // Null when closed, "" for the list, otherwise one page of it
    var settings by rememberSaveable { mutableStateOf<String?>(null) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val chrome = remember { Chrome(settings = { settings = "" }, menu = { scope.launch { drawer.open() } }) }

    fun go(toTab: Int?, page: String? = null) {
        if (toTab != null) tab = toTab
        settings = page
        scope.launch { drawer.close() }
    }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }

    // The drawer opens from the right, under its button; flipping the direction is how Material allows it
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = drawer.isOpen,
            drawerContent = {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    ModalDrawerSheet(drawerContainerColor = Bg, modifier = Modifier.width(300.dp)) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Title("PennyMonkey")
                            TABS.forEachIndexed { i, (label, icon) -> MenuRow(label, icon) { go(i) } }
                            HorizontalDivider(color = Line)
                            PAGES.filter { it.key != "categories" }.forEach { p ->
                                MenuRow(p.title, ICONS.getValue(p.icon)) { go(null, p.key) }
                            }
                        }
                    }
                }
            },
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Scaffold(
                    bottomBar = { if (settings == null) GooBar(TABS, tab) { tab = it } },
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                        val page = settings
                        if (page != null) SettingsScreen(store, page, { settings = it }, { settings = null })
                        else CompositionLocalProvider(LocalChrome provides chrome) {
                            when (tab) {
                                0 -> DashboardScreen(store) { tab = 4 }
                                1 -> ActivityScreen(store)
                                2 -> Column(Modifier.fillMaxSize()) {
                                    Title("Add Money")
                                    AddForm(store, Modifier.weight(1f).padding(bottom = 8.dp), fillHeight = true)
                                }
                                3 -> CardsScreen(store)
                                else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                                    Title("Categories")
                                    CategoryList(store)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, icon: Int, onClick: () -> Unit) = NavigationDrawerItem(
    label = { Text(label) },
    icon = { Image(painterResource(icon), null, Modifier.size(28.dp)) },
    selected = false,
    onClick = onClick,
)
