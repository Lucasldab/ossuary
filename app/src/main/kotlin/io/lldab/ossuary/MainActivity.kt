package io.lldab.ossuary

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.ui.HearthBanner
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

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OssuaryTheme {
                val container = rememberContainer()
                val state by container.state.collectAsState()
                val nav = rememberNavController()
                val current by nav.currentBackStackEntryAsState()
                val route = current?.destination?.route
                Scaffold(
                    topBar = {
                        Column {
                            TopAppBar(
                                title = { Text("Ossuary") },
                                actions = {
                                    IconButton(onClick = { nav.navigate("settings") { launchSingleTop = true } }) {
                                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                                    }
                                },
                            )
                            HearthBanner(state, onOpenSettings = { nav.navigate("settings") { launchSingleTop = true } })
                        }
                    },
                    bottomBar = {
                        NavigationBar {
                            for ((r, label) in TABS) {
                                val shown = if (r == "review" && reviewCount(state) > 0) "$label ${reviewCount(state)}" else label
                                NavigationBarItem(
                                    selected = route == r || (r == "trades" && route?.startsWith("trade/") == true),
                                    onClick = { nav.navigate(r) { launchSingleTop = true; popUpTo("scan") } },
                                    icon = {},
                                    label = { Text(shown) },
                                )
                            }
                        }
                    },
                ) { pad ->
                    NavHost(nav, startDestination = "scan", modifier = Modifier.padding(pad)) {
                        composable("scan") { io.lldab.ossuary.ui.scan.ScanScreen(container) }
                        composable("collection") { io.lldab.ossuary.ui.collection.CollectionScreen(container) }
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

    companion object {
        val TABS = listOf("scan" to "Scan", "collection" to "Collection", "trades" to "Trades", "review" to "Review")

        fun reviewCount(state: CollectionState): Int = io.lldab.ossuary.ui.review.reviewItems(state).size
    }
}
