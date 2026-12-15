package com.thormcp.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thormcp.app.BuildConfig
import com.thormcp.app.R
import com.thormcp.app.service.McpForegroundService
import com.thormcp.app.ui.theme.ThorBorder
import com.thormcp.app.ui.theme.ThorCyan
import com.thormcp.app.ui.theme.ThorEmerald
import com.thormcp.app.ui.theme.ThorMcpTheme
import com.thormcp.app.ui.theme.ThorOledBlack
import com.thormcp.app.ui.theme.ThorSurface
import com.thormcp.app.ui.theme.ThorTextSecondary
import kotlinx.coroutines.launch

private enum class ThorTab(val label: String, val icon: ImageVector) {
    Dashboard("Dashboard", Icons.Rounded.Dns),
    Library("Library", Icons.Rounded.SportsEsports),
    Settings("Settings", Icons.Rounded.Settings),
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        handleShortcutIntent(intent)
        setContent {
            ThorMcpTheme {
                ThorMcpRootScreen(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.setAppInForeground(true)
        viewModel.refreshEnvironmentState()
        viewModel.refreshEmulators()
    }

    override fun onPause() {
        viewModel.setAppInForeground(false)
        super.onPause()
    }

    private fun handleShortcutIntent(intent: Intent?) {
        when (intent?.getStringExtra("extra_shortcut_action")) {
            "start" -> McpForegroundService.start(this)
            "stop" -> McpForegroundService.stop(this)
            "reindex" -> viewModel.triggerReindex(forceFull = true)
        }
        intent?.removeExtra("extra_shortcut_action")
    }
}

@Composable
private fun ThorMcpRootScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by rememberSaveable { mutableStateOf(ThorTab.Dashboard) }

    val serverStatus by viewModel.serverStatus.collectAsStateWithLifecycle()
    val indexStatus by viewModel.indexStatus.collectAsStateWithLifecycle()
    val hubSyncStatus by viewModel.hubSyncStatus.collectAsStateWithLifecycle()
    val recentLogs by viewModel.recentLogs.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val platformStats by viewModel.platformStats.collectAsStateWithLifecycle()
    val totalGames by viewModel.totalGamesCount.collectAsStateWithLifecycle()
    val playedGames by viewModel.playedGamesCount.collectAsStateWithLifecycle()
    val totalStorageBytes by viewModel.totalStorageBytes.collectAsStateWithLifecycle()
    val hasAllFilesAccess by viewModel.hasAllFilesAccess.collectAsStateWithLifecycle()
    val hasOverlayPermission by viewModel.hasOverlayPermission.collectAsStateWithLifecycle()
    val lanIp by viewModel.lanIpAddress.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedPlatformFilter.collectAsStateWithLifecycle()
    val filteredGames by viewModel.filteredGames.collectAsStateWithLifecycle()
    val emulatorSnapshot by viewModel.emulatorSnapshot.collectAsStateWithLifecycle()
    val igdbTestState by viewModel.igdbTestState.collectAsStateWithLifecycle()
    val rommTestState by viewModel.rommTestState.collectAsStateWithLifecycle()
    val hubTestState by viewModel.hubTestState.collectAsStateWithLifecycle()

    val openOverlayPermissionSettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        )
        runCatching { context.startActivity(intent) }
            .onFailure {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                }
            }
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        viewModel.toggleServer(true)
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    Scaffold(
        containerColor = ThorOledBlack,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Surface(color = ThorSurface) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_brand_mark),
                                contentDescription = "ThorMCP",
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = "ThorMCP",
                                style = MaterialTheme.typography.titleMedium,
                                color = ThorCyan,
                            )
                            MiniBadge(
                                text = "v${BuildConfig.VERSION_NAME}",
                                color = ThorTextSecondary,
                            )
                        }
                        StatusPill(
                            text = if (serverStatus.isRunning) ":${serverStatus.port}" else "IDLE",
                            color = if (serverStatus.isRunning) ThorEmerald else ThorTextSecondary,
                            pulsing = serverStatus.isRunning,
                        )
                    }
                    HorizontalDivider(color = ThorBorder, thickness = 1.dp)
                }
            }
        },
        bottomBar = {
            Surface(color = ThorSurface) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(color = ThorBorder, thickness = 1.dp)
                    NavigationBar(
                        containerColor = ThorSurface,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        modifier = Modifier.height(58.dp),
                    ) {
                        ThorTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ThorCyan,
                                    selectedTextColor = ThorCyan,
                                    indicatorColor = ThorCyan.copy(alpha = 0.14f),
                                    unselectedIconColor = ThorTextSecondary,
                                    unselectedTextColor = ThorTextSecondary,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (currentTab) {
                ThorTab.Dashboard -> DashboardScreen(
                    serverStatus = serverStatus,
                    indexStatus = indexStatus,
                    hubSyncStatus = hubSyncStatus,
                    settings = settings,
                    hasAllFilesAccess = hasAllFilesAccess,
                    hasOverlayPermission = hasOverlayPermission,
                    lanIp = lanIp,
                    totalGames = totalGames,
                    playedGames = playedGames,
                    totalStorageBytes = totalStorageBytes,
                    platformStats = platformStats,
                    recentLogs = recentLogs,
                    onRequestOverlayPermission = openOverlayPermissionSettings,
                    onToggleServer = { enable ->
                        if (enable && ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.toggleServer(enable)
                        }
                    },
                    onReindex = { viewModel.triggerReindex(forceFull = false) },
                    onSyncToHub = { viewModel.syncToHubNow(force = true) },
                    onClearLogs = viewModel::clearLogs,
                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                )

                ThorTab.Library -> LibraryScreen(
                    searchQuery = searchQuery,
                    selectedFilter = selectedFilter,
                    platformStats = platformStats,
                    games = filteredGames,
                    onSearchChange = viewModel::setSearchQuery,
                    onFilterChange = viewModel::setPlatformFilter,
                    loadCompatibleEmulators = viewModel::compatibleEmulatorsFor,
                    onLaunchGame = viewModel::launchGame,
                    onReindex = { viewModel.triggerReindex(forceFull = false) },
                    onOpenSettings = { currentTab = ThorTab.Settings },
                )

                ThorTab.Settings -> SettingsScreen(
                    settings = settings,
                    serverStatus = serverStatus,
                    hubSyncStatus = hubSyncStatus,
                    hasOverlayPermission = hasOverlayPermission,
                    emulatorSnapshot = emulatorSnapshot,
                    igdbTestState = igdbTestState,
                    rommTestState = rommTestState,
                    hubTestState = hubTestState,
                    resolveTreeUri = viewModel::resolveTreeUriToPath,
                    onRequestOverlayPermission = openOverlayPermissionSettings,
                    onUpdateSettings = viewModel::updateSettings,
                    onRestartServer = viewModel::restartServerIfRunning,
                    onGenerateBearerToken = viewModel::generateBearerToken,
                    onTestIgdb = viewModel::testIgdbConnection,
                    onTestRomm = viewModel::testRommConnection,
                    onTestHub = viewModel::testHubConnection,
                    onSyncToHub = { viewModel.syncToHubNow(force = true) },
                    onRefreshEmulators = viewModel::refreshEmulators,
                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                )
            }
        }
    }
}
