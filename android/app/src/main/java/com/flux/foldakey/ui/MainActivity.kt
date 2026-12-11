package com.flux.foldakey.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import com.flux.foldakey.FluxApplication

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as FluxApplication
        setContent {
            FluxStudioTheme {
                FluxStudioApp(app)
            }
        }
    }
}

private data class NavDestination(val label: String, val icon: ImageVector)

@Composable
private fun FluxStudioApp(app: FluxApplication) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val activeSetup by app.repository.activeSetup.collectAsState()
    val allSetups by app.repository.setups.collectAsState()
    val personalDict by app.repository.personalDictionary.collectAsState()
    val syncConfig by app.repository.syncConfig.collectAsState()
    val syncState by app.syncManager.uiState.collectAsState()

    val destinations = listOf(
        NavDestination("Home", Icons.Rounded.Home),
        NavDestination("Layout", Icons.Rounded.Build),
        NavDestination("Themes", Icons.Rounded.Edit),
        NavDestination("Gestures", Icons.Rounded.Star),
        NavDestination("Sync", Icons.Rounded.Refresh),
    )

    // Adaptive navigation: NavigationRail when unfolded / tablet (>=600dp), Bottom Bar when folded
    val useRail = LocalConfiguration.current.screenWidthDp >= 600

    val content: @Composable (Modifier) -> Unit = { mod ->
        Box(mod.fillMaxSize()) {
            when (selectedTab) {
                0 -> DashboardScreen(
                    activeSetup = activeSetup,
                    allSetups = allSetups,
                    syncState = syncState,
                    repository = app.repository,
                    onNavigateTab = { selectedTab = it },
                )
                1 -> LayoutStudioScreen(
                    setup = activeSetup,
                    repository = app.repository,
                )
                2 -> ThemeStudioScreen(
                    setup = activeSetup,
                    repository = app.repository,
                )
                3 -> GestureScriptLabScreen(
                    setup = activeSetup,
                    repository = app.repository,
                    scriptEngine = app.scriptEngine,
                )
                4 -> TypingAndSyncScreen(
                    setup = activeSetup,
                    personalDict = personalDict,
                    syncConfig = syncConfig,
                    syncState = syncState,
                    repository = app.repository,
                    syncManager = app.syncManager,
                )
            }
        }
    }

    if (useRail) {
        Scaffold { innerPadding ->
            Row(Modifier.fillMaxSize().padding(innerPadding)) {
                NavigationRail {
                    destinations.forEachIndexed { idx, dest ->
                        NavigationRailItem(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label) },
                        )
                    }
                }
                content(Modifier.weight(1f))
            }
        }
    } else {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    destinations.forEachIndexed { idx, dest ->
                        NavigationBarItem(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label) },
                        )
                    }
                }
            },
        ) { innerPadding ->
            content(Modifier.padding(innerPadding))
        }
    }
}
