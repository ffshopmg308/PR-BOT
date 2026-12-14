package com.example.ui.navigation

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.domain.model.BotCommand
import com.example.ui.screens.ActivityScreen
import com.example.ui.screens.DiagnosticScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.viewmodel.PrBotViewModel

object Routes {
    const val HOME = "home"
    const val ACTIVITY = "activity"
    const val HISTORY = "history"
    const val DIAGNOSTIC = "diagnostic"
    const val SETTINGS = "settings"
}

private data class NavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val destinations = listOf(
    NavDestination(Routes.HOME, "Accueil", Icons.Filled.Home, Icons.Outlined.Home),
    NavDestination(Routes.ACTIVITY, "Activité", Icons.Filled.Analytics, Icons.Outlined.Analytics),
    NavDestination(Routes.HISTORY, "Historique", Icons.Filled.History, Icons.Outlined.History),
    NavDestination(Routes.DIAGNOSTIC, "Diagnostic", Icons.Filled.Build, Icons.Outlined.Build),
    NavDestination(Routes.SETTINGS, "Paramètres", Icons.Filled.Settings, Icons.Outlined.Settings)
)

@Composable
fun PrBotApp(viewModel: PrBotViewModel = viewModel()) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val machineState by viewModel.machineState.collectAsStateWithLifecycle()
    val insight by viewModel.activityInsight.collectAsStateWithLifecycle()
    val accessibilityEnabled by viewModel.accessibilityEnabled.collectAsStateWithLifecycle()
    val installedBrowsers by viewModel.installedBrowsers.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val pendingHumanConfirmation by viewModel.pendingHumanConfirmation.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var askedNotificationOnce by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* Graceful: foreground service runs even if notifications denied */ }
    )

    LaunchedEffect(statusBanner) {
        statusBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    // Recovery dialog if unexpected shutdown occurred in a prior session
    if (machineState.pendingRecoveryPrompt) {
        AlertDialog(
            onDismissRequest = { viewModel.resolveRecovery(false) },
            title = { Text("Session précédente détectée") },
            text = {
                Text(
                    "Une session interrompue comptait ${machineState.progress.interruptedPreviousCount}/${machineState.progress.taskCap} tâches confirmées. Voulez-vous reprendre ce compteur ou repartir à 0/${machineState.progress.taskCap} ?"
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.resolveRecovery(true) },
                    modifier = Modifier.testTag("recovery_resume_button")
                ) {
                    Text("Reprendre")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { viewModel.resolveRecovery(false) },
                    modifier = Modifier.testTag("recovery_reset_button")
                ) {
                    Text("Repartir à 0")
                }
            }
        )
    }

    // Human confirmation dialog before any third-party interaction
    pendingHumanConfirmation?.let { match ->
        AlertDialog(
            onDismissRequest = { viewModel.confirmHumanAction(false) },
            title = { Text("Validation humaine requise") },
            text = {
                Text(
                    "État détecté : ${match.detectedState.labelFr}\n" +
                        "Élément : ${match.matchedText}\n" +
                        "Confiance : ${(match.confidence * 100).toInt()}%\n\n" +
                        "${match.decisionReason}\n\nConfirmez-vous cette interaction ?"
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmHumanAction(true) },
                    modifier = Modifier.testTag("confirm_human_approve")
                ) {
                    Text("Confirmer l'action")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { viewModel.confirmHumanAction(false) },
                    modifier = Modifier.testTag("confirm_human_cancel")
                ) {
                    Text("Annuler / Pause")
                }
            }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable(Routes.HOME) {
                        HomeScreen(
                            machineState = machineState,
                            settings = settings,
                            insight = insight,
                            telemetry = telemetry,
                            accessibilityEnabled = accessibilityEnabled,
                            installedBrowsers = installedBrowsers,
                            onCommand = { cmd ->
                                if (cmd == BotCommand.START &&
                                    !askedNotificationOnce &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                ) {
                                    askedNotificationOnce = true
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                viewModel.sendCommand(cmd)
                            },
                            onLaunchLocalDemo = viewModel::launchLocalDemo,
                            onOpenAccessibilitySettings = viewModel::openAccessibilitySettings
                        )
                    }
                    composable(Routes.ACTIVITY) {
                        ActivityScreen(
                            machineState = machineState,
                            insight = insight,
                            onRunScenario = viewModel::runScenario
                        )
                    }
                    composable(Routes.HISTORY) {
                        HistoryScreen(
                            history = history,
                            onCopyExport = viewModel::exportHistoryAndLogsToClipboard,
                            onShareExport = viewModel::shareExportJson,
                            onClearHistory = viewModel::clearHistory
                        )
                    }
                    composable(Routes.DIAGNOSTIC) {
                        DiagnosticScreen(
                            accessibilityEnabled = accessibilityEnabled,
                            insight = insight,
                            telemetry = telemetry,
                            installedBrowsers = installedBrowsers,
                            logs = logs,
                            onRefresh = viewModel::refreshDiagnostics,
                            onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                            onClearLogs = viewModel::clearLogs
                        )
                    }
                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            settings = settings,
                            installedBrowsers = installedBrowsers,
                            onBrowserSelected = viewModel::setBrowserPackage,
                            onPerformanceModeChanged = viewModel::setPerformanceMode,
                            onOcrThresholdChanged = viewModel::setOcrThreshold,
                            onAnalysisIntervalChanged = viewModel::setAnalysisIntervalMs,
                            onTaskCapChanged = viewModel::setTaskCap,
                            onPauseMinutesChanged = viewModel::setPauseMinutes,
                            onCounterModeChanged = viewModel::setCounterMode,
                            onLanguageChanged = viewModel::setLanguage,
                            onDetailedLoggingChanged = viewModel::setDetailedLogging,
                            onOperatingModeChanged = viewModel::setOperatingMode,
                            onTargetUrlChanged = viewModel::setTargetSiteUrl
                        )
                    }
                }
            }
        }
    }
}
