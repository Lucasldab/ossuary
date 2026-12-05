package io.lldab.ossuary

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.lldab.ossuary.ui.theme.OssuaryTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OssuaryTheme {
                val nav = rememberNavController()
                val current by nav.currentBackStackEntryAsState()
                Scaffold(bottomBar = {
                    NavigationBar {
                        for ((route, label) in TABS) {
                            NavigationBarItem(
                                selected = current?.destination?.route == route,
                                onClick = { nav.navigate(route) { launchSingleTop = true; popUpTo("scan") } },
                                icon = {},
                                label = { Text(label) },
                            )
                        }
                    }
                }) { pad ->
                    NavHost(nav, startDestination = "scan", modifier = Modifier.padding(pad)) {
                        for ((route, label) in TABS + ("settings" to "Settings")) {
                            composable(route) { Box(Modifier.fillMaxSize()) { Text(label) } }
                        }
                    }
                }
            }
        }
    }

    companion object {
        val TABS = listOf("scan" to "Scan", "collection" to "Collection", "review" to "Review")
    }
}
