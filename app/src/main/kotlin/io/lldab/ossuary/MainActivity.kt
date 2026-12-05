package io.lldab.ossuary

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.ui.HearthBanner
import io.lldab.ossuary.ui.LocalNotifier
import io.lldab.ossuary.ui.Notifier
import io.lldab.ossuary.ui.TermSnackbarHost
import io.lldab.ossuary.ui.settings.SettingsScreen
import io.lldab.ossuary.ui.theme.OssuaryTheme
import kotlinx.coroutines.launch

@Composable
fun rememberContainer(): AppContainer = (LocalContext.current.applicationContext as OssuaryApp).container

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        val container = (application as OssuaryApp).container
        lifecycleScope.launch { container.collection.sync() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OssuaryTheme {
                val container = rememberContainer()
                val state by container.state.collectAsState()
                val nav = rememberNavController()
                val snackbar = remember { SnackbarHostState() }
                // the activity's scope: no screen leaving can cancel an action or its Undo
                val notifier = remember { Notifier(snackbar, lifecycleScope, (application as OssuaryApp).appScope) }
                val current by nav.currentBackStackEntryAsState()
                val route = current?.destination?.route
                CompositionLocalProvider(LocalNotifier provides notifier) {
                    Scaffold(
                        snackbarHost = { TermSnackbarHost(snackbar) },
                        topBar = {
                            Box(Modifier.statusBarsPadding()) {
                                HearthBanner(state, onOpenSettings = { nav.navigate("settings") { launchSingleTop = true } })
                            }
                        },
                        bottomBar = {
                            NavigationBar {
                                val base = route?.substringBefore("?")
                                for ((r, label) in TABS) {
                                    val shown = if (r == "review" && reviewCount(state) > 0) "$label ${reviewCount(state)}" else label
                                    NavigationBarItem(
                                        selected = base == r || (r == "trades" && route?.startsWith("trade/") == true) ||
                                            (r == "collection" && (base == "decks" || route?.startsWith("deck/") == true)),
                                        onClick = {
                                            // Settings is no part of a tab: leave it first, so saveState never keeps it in a tab
                                            if (route == "settings") nav.popBackStack()
                                            nav.navigate(r) {
                                                launchSingleTop = true
                                                restoreState = true
                                                popUpTo("scan") { saveState = true }
                                            }
                                        },
                                        icon = {},
                                        label = { Text(shown) },
                                    )
                                }
                            }
                        },
                    ) { pad ->
                        NavHost(nav, startDestination = "scan", modifier = Modifier.padding(pad)) {
                            composable("scan") { io.lldab.ossuary.ui.scan.ScanScreen(container) }
                            composable("collection?q={q}", arguments = listOf(navArgument("q") {
                                type = NavType.StringType; nullable = true; defaultValue = null
                            })) { entry ->
                                io.lldab.ossuary.ui.collection.CollectionScreen(
                                    container, entry.arguments?.getString("q"),
                                    onOpenSettings = { nav.navigate("settings") { launchSingleTop = true } },
                                    onDecks = { nav.navigate("decks") { launchSingleTop = true } },
                                )
                            }
                            composable("decks") {
                                io.lldab.ossuary.ui.decks.DecksScreen(container, onOpen = { nav.navigate("deck/$it") { launchSingleTop = true } }, onBack = { nav.popBackStack() })
                            }
                            composable("deck/{uuid}") { entry ->
                                io.lldab.ossuary.ui.decks.DeckScreen(
                                    container, entry.arguments?.getString("uuid").orEmpty(),
                                    onFind = { q -> nav.navigate("collection?q=" + Uri.encode(q)) },
                                    onBack = { nav.popBackStack() },
                                )
                            }
                            composable("trades") { io.lldab.ossuary.ui.trades.TradesScreen(container, onOpen = { nav.navigate("trade/$it") }) }
                            composable("trade/{uuid}") { entry ->
                                io.lldab.ossuary.ui.trades.TradeScreen(
                                    container, entry.arguments?.getString("uuid").orEmpty(),
                                    onScan = { nav.navigate("scan") { launchSingleTop = true; popUpTo("scan") } },
                                    onBack = { nav.popBackStack() },
                                )
                            }
                            composable("review") { io.lldab.ossuary.ui.review.ReviewScreen(container) }
                            composable("settings") { SettingsScreen(container) }
                        }
                    }
                }
            }
        }
    }

    companion object {
        val TABS = listOf("scan" to "Scan", "collection" to "Collection", "trades" to "Trades", "review" to "Review")

        fun reviewCount(state: CollectionState): Int = io.lldab.ossuary.ui.review.reviewItems(state).size
    }
}
