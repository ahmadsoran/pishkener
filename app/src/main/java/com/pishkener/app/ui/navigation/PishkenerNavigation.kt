package com.pishkener.app.ui.navigation

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.pishkener.app.core.model.PollingFocus
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.components.ForcedInitialCarProfileSetupScreen
import com.pishkener.app.ui.screens.assistant.AssistantScreen
import com.pishkener.app.ui.screens.dashboard.DashboardScreen
import com.pishkener.app.ui.screens.diagnostics.DiagnosticsScreen
import com.pishkener.app.ui.screens.drivetest.DriveTestScreen
import com.pishkener.app.ui.screens.history.HistoryScreen
import com.pishkener.app.ui.screens.hud.HudScreen
import com.pishkener.app.ui.screens.settings.SettingsScreen
import kotlin.coroutines.cancellation.CancellationException

enum class NavTab(
    val labelKey: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    LIVE("nav.live", Icons.Rounded.Speed, Icons.Outlined.Speed),
    SCAN("nav.scan", Icons.Rounded.Search, Icons.Outlined.Search),
    AI("nav.ai", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    DRIVE("nav.drive", Icons.Rounded.DirectionsCar, Icons.Outlined.DirectionsCar),
    LOGS("nav.logs", Icons.Rounded.History, Icons.Outlined.History)
}

object PishkenerRoutes {
    const val MAIN = "main"
    const val SETTINGS = "settings"
    const val HUD = "hud"
}

@Composable
fun PishkenerAppNavigation(
    repository: PishkenerRepository
) {
    val hasConfiguredCarProfile by repository.preferences.hasConfiguredCarProfile.collectAsState()

    if (!hasConfiguredCarProfile) {
        ForcedInitialCarProfileSetupScreen(
            repository = repository,
            onProfileConfirmed = {
                repository.preferences.saveHasConfiguredCarProfile(true)
            }
        )
    } else {
        val navController = rememberNavController()

        NavHost(
            navController = navController,
            startDestination = PishkenerRoutes.MAIN,
            enterTransition = { fadeIn(tween(180)) },
            exitTransition = { fadeOut(tween(140)) },
            popEnterTransition = { fadeIn(tween(180)) },
            popExitTransition = { fadeOut(tween(140)) }
        ) {
            composable(PishkenerRoutes.MAIN) {
                MainAppScreen(
                    repository = repository,
                    onNavigateToHud = {
                        repository.setActivePollingFocus(PollingFocus.HUD)
                        navController.navigate(PishkenerRoutes.HUD)
                    },
                    onNavigateToSettings = { navController.navigate(PishkenerRoutes.SETTINGS) }
                )
            }
            composable(PishkenerRoutes.SETTINGS) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SettingsScreen(
                        repository = repository,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
            composable(PishkenerRoutes.HUD) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Black,
                    shape = RoundedCornerShape(0.dp)
                ) {
                    HudScreen(
                        repository = repository,
                        onClose = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MainAppScreen(
    repository: PishkenerRepository,
    onNavigateToHud: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val tabBackStack = remember { mutableStateListOf(NavTab.LIVE) }
    val currentTab = tabBackStack.last()
    val isImeVisible = WindowInsets.isImeVisible
    var pendingAiPrompt by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(currentTab) {
        when (currentTab) {
            NavTab.LIVE -> repository.setActivePollingFocus(PollingFocus.DASHBOARD_DRIVE)
            NavTab.DRIVE -> repository.setActivePollingFocus(PollingFocus.DRIVE_TEST)
            else -> repository.setActivePollingFocus(PollingFocus.BACKGROUND)
        }
    }

    PredictiveBackHandler(enabled = tabBackStack.size > 1) { progressFlow ->
        try {
            progressFlow.collect { }
            if (tabBackStack.size > 1) tabBackStack.removeAt(tabBackStack.lastIndex)
        } catch (_: CancellationException) {
            // Cancelled gesture
        }
    }

    val onTabSelect: (NavTab) -> Unit = { tab ->
        if (tab != currentTab) {
            if (tab == NavTab.LIVE) {
                tabBackStack.clear()
                tabBackStack.add(NavTab.LIVE)
            } else {
                tabBackStack.removeAll { it == tab }
                tabBackStack.add(tab)
            }
        }
    }

    val openAiWithPrompt: (String?) -> Unit = { prompt ->
        pendingAiPrompt = prompt
        onTabSelect(NavTab.AI)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!isImeVisible) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                        modifier = Modifier.height(62.dp)
                    ) {
                        NavTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            val tabLabel = tr(tab.labelKey)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { onTabSelect(tab) },
                                alwaysShowLabel = true,
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tabLabel,
                                        modifier = Modifier.size(21.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = tabLabel,
                                        fontSize = 10.5.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = { fadeIn(tween(140)).togetherWith(fadeOut(tween(100))) },
                label = "MainTabSwitch"
            ) { targetTab ->
                when (targetTab) {
                    NavTab.LIVE -> DashboardScreen(
                        repository = repository,
                        onNavigateToHud = onNavigateToHud,
                        onNavigateToSettings = onNavigateToSettings,
                        onNavigateToDriveTest = { onTabSelect(NavTab.DRIVE) }
                    )
                    NavTab.SCAN -> DiagnosticsScreen(
                        repository = repository,
                        onAskAi = { prompt -> openAiWithPrompt(prompt) }
                    )
                    NavTab.AI -> AssistantScreen(
                        repository = repository,
                        initialPrompt = pendingAiPrompt,
                        onInitialPromptConsumed = { pendingAiPrompt = null }
                    )
                    NavTab.DRIVE -> {
                        val analyzeDrivePrompt = tr("nav.prompt_analyze_drive_test")
                        DriveTestScreen(
                            repository = repository,
                            onNavigateToAiReport = { openAiWithPrompt(analyzeDrivePrompt) }
                        )
                    }
                    NavTab.LOGS -> {
                        val analyzeLogPrompt = tr("nav.prompt_analyze_latest_log")
                        HistoryScreen(
                            repository = repository,
                            onNavigateToAiReport = { openAiWithPrompt(analyzeLogPrompt) }
                        )
                    }
                }
            }
        }
    }
}
