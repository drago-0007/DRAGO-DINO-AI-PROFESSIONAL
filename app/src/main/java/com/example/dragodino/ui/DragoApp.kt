package com.example.dragodino.ui

import android.Manifest
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.dragodino.ui.components.NeonScanlineBackground
import com.example.dragodino.ui.screens.HistoryScreen
import com.example.dragodino.ui.screens.HomeScreen
import com.example.dragodino.ui.screens.SettingsScreen
import com.example.ui.theme.DragoDinoTheme
import com.example.ui.theme.DragoSurface
import com.example.ui.theme.DragoTextMuted

@Composable
fun DragoApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
    val engineState by viewModel.engineState.collectAsStateWithLifecycle()
    val isCaptureRunning by viewModel.isCaptureRunning.collectAsStateWithLifecycle()
    val liveGame by viewModel.liveGame.collectAsStateWithLifecycle()
    val performance by viewModel.performance.collectAsStateWithLifecycle()
    val startupSteps by viewModel.startupSteps.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val personalBest by viewModel.personalBestScore.collectAsStateWithLifecycle()

    val projectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.onMediaProjectionConsentResult(result.resultCode, result.data)
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshCapabilities()
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                UiEvent.RequestMediaProjectionConsent -> {
                    try {
                        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
                            as MediaProjectionManager
                        projectionLauncher.launch(mpm.createScreenCaptureIntent())
                    } catch (ex: Exception) {
                        snackbarHostState.showSnackbar(
                            "MediaProjection unavailable: ${ex.message ?: "unsupported"}"
                        )
                    }
                }
                is UiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
            }
        }
    }

    // Re-check independent permissions & Chrome availability every time the user returns to the app
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshCapabilities()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Back from secondary tabs returns to Home
    if (selectedTab != AppTab.HOME) {
        BackHandler { viewModel.selectTab(AppTab.HOME) }
    }

    DragoDinoTheme(preset = settings.themePreset) {
        NeonScanlineBackground {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 840.dp

                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!useRail) {
                            DragoBottomBar(
                                selectedTab = selectedTab,
                                onSelectTab = viewModel::selectTab
                            )
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useRail) {
                            DragoNavigationRail(
                                selectedTab = selectedTab,
                                onSelectTab = viewModel::selectTab
                            )
                        }

                        when (selectedTab) {
                            AppTab.HOME -> HomeScreen(
                                engineState = engineState,
                                isCaptureRunning = isCaptureRunning,
                                capabilities = capabilities,
                                settings = settings,
                                liveGame = liveGame,
                                performance = performance,
                                startupSteps = startupSteps,
                                logs = logs,
                                lastError = lastError,
                                onStartDino = viewModel::onStartDinoPressed,
                                onPause = viewModel::onPausePressed,
                                onResume = viewModel::onResumePressed,
                                onEmergencyStop = viewModel::onEmergencyStopPressed,
                                onRefresh = viewModel::refreshCapabilities,
                                onOpenChrome = viewModel::openChromeDinoManually,
                                onCopyUrl = viewModel::copyDinoUrl,
                                onEnableAccessibility = viewModel::openAccessibilitySettings,
                                onDismissError = viewModel::dismissError
                            )

                            AppTab.HISTORY -> HistoryScreen(
                                sessions = sessions,
                                personalBestScore = personalBest,
                                onDeleteSession = viewModel::deleteSession
                            )

                            AppTab.SETTINGS -> SettingsScreen(
                                settings = settings,
                                capabilities = capabilities,
                                sessionCount = sessions.size,
                                onSelectTheme = viewModel::setThemePreset,
                                onToggleSound = viewModel::setSoundEnabled,
                                onToggleHaptic = viewModel::setHapticEnabled,
                                onToggleAutoRestart = viewModel::setAutoRestartEnabled,
                                onSelectPerformanceMode = viewModel::setPerformanceMode,
                                onEnableAccessibility = viewModel::openAccessibilitySettings,
                                onOpenNotifications = viewModel::openNotificationSettings,
                                onRequestNotificationsPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationLauncher.launch(
                                            Manifest.permission.POST_NOTIFICATIONS
                                        )
                                    } else {
                                        viewModel.openNotificationSettings()
                                    }
                                },
                                onClearHistory = viewModel::clearAllHistory
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DragoBottomBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    NavigationBar(
        containerColor = DragoSurface.copy(alpha = 0.96f),
        tonalElevation = 0.dp
    ) {
        AppTab.entries.forEach { tab ->
            val selected = selectedTab == tab
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                icon = {
                    Icon(
                        imageVector = tabIcon(tab, selected),
                        contentDescription = tabLabel(tab)
                    )
                },
                label = {
                    Text(
                        text = tabLabel(tab),
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = accent,
                    selectedTextColor = accent,
                    indicatorColor = accent.copy(alpha = 0.14f),
                    unselectedIconColor = DragoTextMuted,
                    unselectedTextColor = DragoTextMuted
                )
            )
        }
    }
}

@Composable
private fun DragoNavigationRail(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    NavigationRail(
        containerColor = DragoSurface.copy(alpha = 0.96f),
        modifier = Modifier
            .fillMaxHeight()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Spacer(modifier = Modifier.weight(1f))
        AppTab.entries.forEach { tab ->
            val selected = selectedTab == tab
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                modifier = Modifier.testTag("nav_rail_${tab.name.lowercase()}"),
                icon = {
                    Icon(
                        imageVector = tabIcon(tab, selected),
                        contentDescription = tabLabel(tab)
                    )
                },
                label = {
                    Text(
                        text = tabLabel(tab),
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = accent,
                    selectedTextColor = accent,
                    indicatorColor = accent.copy(alpha = 0.14f),
                    unselectedIconColor = DragoTextMuted,
                    unselectedTextColor = DragoTextMuted
                )
            )
        }
        Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun tabLabel(tab: AppTab): String = when (tab) {
    AppTab.HOME -> stringResource(R.string.nav_home)
    AppTab.HISTORY -> stringResource(R.string.nav_history)
    AppTab.SETTINGS -> stringResource(R.string.nav_settings)
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.HOME -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
    AppTab.HISTORY -> if (selected) Icons.Filled.History else Icons.Outlined.History
    AppTab.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
}
