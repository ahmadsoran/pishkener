package com.pishkener.app.ui.navigation

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.ui.components.ForcedInitialCarProfileSetupScreen
import com.pishkener.app.ui.screens.assistant.AssistantScreen
import com.pishkener.app.ui.screens.dashboard.DashboardScreen
import com.pishkener.app.ui.screens.diagnostics.DiagnosticsScreen
import com.pishkener.app.ui.screens.drivetest.DriveTestScreen
import com.pishkener.app.ui.screens.history.HistoryScreen
import com.pishkener.app.ui.screens.hud.HudScreen
import com.pishkener.app.ui.screens.settings.SettingsScreen
import com.pishkener.app.ui.screens.splash.SplashScreen
import kotlin.coroutines.cancellation.CancellationException

enum class NavTab(val title: String, val icon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Default.Speed),
    DRIVE_TEST("Drive Test", Icons.Default.DirectionsCar),
    DIAGNOSTICS("Diagnostics", Icons.Default.Search),
    ASSISTANT("Mechanic", Icons.Default.AutoAwesome),
    HISTORY("History", Icons.Default.History)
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
    var showSplash by rememberSaveable { mutableStateOf(true) }
    val hasConfiguredCarProfile by repository.preferences.hasConfiguredCarProfile.collectAsState()

    if (showSplash) {
        SplashScreen(
            onSplashComplete = {
                showSplash = false
            }
        )
    } else if (!hasConfiguredCarProfile) {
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
            enterTransition = {
                slideInHorizontally(
                    initialOffsetX = { fullWidth -> fullWidth },
                    animationSpec = tween(350, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(350))
            },
            exitTransition = {
                slideOutHorizontally(
                    targetOffsetX = { fullWidth -> -fullWidth / 4 },
                    animationSpec = tween(350, easing = FastOutSlowInEasing)
                ) + scaleOut(
                    targetScale = 0.92f,
                    transformOrigin = TransformOrigin(0.5f, 0.5f),
                    animationSpec = tween(350, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(300))
            },
            popEnterTransition = {
                slideInHorizontally(
                    initialOffsetX = { fullWidth -> -fullWidth / 4 },
                    animationSpec = tween(350, easing = FastOutSlowInEasing)
                ) + scaleIn(
                    initialScale = 0.90f,
                    transformOrigin = TransformOrigin(0.5f, 0.5f),
                    animationSpec = tween(350, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(300))
            },
            popExitTransition = {
                scaleOut(
                    targetScale = 0.85f,
                    transformOrigin = TransformOrigin(0.5f, 0.5f),
                    animationSpec = tween(350, easing = FastOutSlowInEasing)
                ) + slideOutHorizontally(
                    targetOffsetX = { fullWidth -> fullWidth },
                    animationSpec = tween(350, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(250))
            }
        ) {
            composable(PishkenerRoutes.MAIN) {
                MainAppScreen(
                    repository = repository,
                    onNavigateToHud = { navController.navigate(PishkenerRoutes.HUD) },
                    onNavigateToSettings = { navController.navigate(PishkenerRoutes.SETTINGS) }
                )
            }
            composable(PishkenerRoutes.SETTINGS) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(24.dp)
                ) {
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
                    shape = RoundedCornerShape(24.dp)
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
    val tabBackStack = remember { mutableStateListOf(NavTab.DASHBOARD) }
    val currentTab = tabBackStack.last()

    var backProgress by remember { mutableFloatStateOf(0f) }
    var isBackSwiping by remember { mutableStateOf(false) }
    val isImeVisible = WindowInsets.isImeVisible

    // Intercept system/gesture back when there are sub-screens in the backstack
    PredictiveBackHandler(enabled = tabBackStack.size > 1) { progressFlow ->
        try {
            isBackSwiping = true
            progressFlow.collect { backEvent ->
                backProgress = backEvent.progress
            }
            // Committed back gesture / button press: pop to previous tab
            if (tabBackStack.size > 1) {
                tabBackStack.removeAt(tabBackStack.lastIndex)
            }
        } catch (e: CancellationException) {
            // User cancelled back gesture by sliding back towards the edge
        } finally {
            isBackSwiping = false
            backProgress = 0f
        }
    }

    val onTabSelect: (NavTab) -> Unit = { tab ->
        if (tab != currentTab) {
            if (tab == NavTab.DASHBOARD) {
                // Popping back to primary Dashboard resets intermediate sub-tabs
                tabBackStack.clear()
                tabBackStack.add(NavTab.DASHBOARD)
            } else {
                tabBackStack.removeAll { it == tab }
                tabBackStack.add(tab)
            }
        }
    }

    Scaffold(
        bottomBar = {
            if (!isImeVisible) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary
                ) {
                    NavTab.values().forEach { tab ->
                        NavigationBarItem(
                            selected = currentTab == tab,
                            onClick = { onTabSelect(tab) },
                            icon = { Icon(tab.icon, contentDescription = tab.title) },
                            label = { Text(tab.title, style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                indicatorColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        )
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
            if (isBackSwiping && tabBackStack.size > 1) {
                val prevTab = tabBackStack[tabBackStack.lastIndex - 1]

                // Destination underneath: scales up and becomes opaque as current screen retreats
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val scale = 0.90f + (backProgress * 0.10f)
                            scaleX = scale
                            scaleY = scale
                            alpha = 0.6f + (backProgress * 0.4f)
                        }
                ) {
                    TabContent(
                        tab = prevTab,
                        repository = repository,
                        onNavigateToHud = onNavigateToHud,
                        onNavigateToSettings = onNavigateToSettings,
                        onNavigateToAiReport = { onTabSelect(NavTab.ASSISTANT) }
                    )
                }

                // Foreground screen: scales down ("comes down"), rounds corners, and slides out
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val scale = 1f - (backProgress * 0.14f)
                            scaleX = scale
                            scaleY = scale
                            translationX = backProgress * 120f
                            alpha = 1f - (backProgress * 0.25f)
                            shape = RoundedCornerShape((backProgress * 28).dp)
                            clip = true
                        }
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    TabContent(
                        tab = currentTab,
                        repository = repository,
                        onNavigateToHud = onNavigateToHud,
                        onNavigateToSettings = onNavigateToSettings,
                        onNavigateToAiReport = { onTabSelect(NavTab.ASSISTANT) }
                    )
                }
            } else {
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(220)) +
                                slideInHorizontally(animationSpec = tween(220)) { width -> width / 8 })
                            .togetherWith(
                                fadeOut(animationSpec = tween(180)) +
                                        slideOutHorizontally(animationSpec = tween(180)) { width -> -width / 8 }
                            )
                    },
                    label = "TabContentAnimation"
                ) { targetTab ->
                    TabContent(
                        tab = targetTab,
                        repository = repository,
                        onNavigateToHud = onNavigateToHud,
                        onNavigateToSettings = onNavigateToSettings,
                        onNavigateToAiReport = { onTabSelect(NavTab.ASSISTANT) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TabContent(
    tab: NavTab,
    repository: PishkenerRepository,
    onNavigateToHud: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToAiReport: () -> Unit
) {
    when (tab) {
        NavTab.DASHBOARD -> DashboardScreen(
            repository = repository,
            onNavigateToHud = onNavigateToHud,
            onNavigateToSettings = onNavigateToSettings
        )
        NavTab.DRIVE_TEST -> DriveTestScreen(
            repository = repository,
            onNavigateToAiReport = onNavigateToAiReport
        )
        NavTab.DIAGNOSTICS -> DiagnosticsScreen(repository = repository)
        NavTab.ASSISTANT -> AssistantScreen(repository = repository)
        NavTab.HISTORY -> HistoryScreen(
            repository = repository,
            onNavigateToAiReport = onNavigateToAiReport
        )
    }
}
