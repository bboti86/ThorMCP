package com.thormcp.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Environment
import android.os.IBinder
import android.os.PowerManager
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import com.thormcp.app.R
import com.thormcp.app.ThorMcpApplication
import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.mcp.KtorMcpHost
import com.thormcp.app.ui.MainActivity
import io.modelcontextprotocol.kotlin.sdk.server.Server
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class McpForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var mcpServer: Server? = null
    private var ktorHost: KtorMcpHost? = null
    private var monitorJob: Job? = null
    private var periodicIndexJob: Job? = null
    private var settingsWatchJob: Job? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Volatile
    private var currentSettings: AppSettings = AppSettings()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        when (action) {
            ACTION_STOP -> {
                stopServerAndSelf()
                return START_NOT_STICKY
            }
            ACTION_REINDEX -> {
                val alreadyRunning = ktorHost != null
                if (!alreadyRunning) {
                    startForegroundCompat("Re-indexing ThorMCP library...")
                }
                triggerReindex(forceFull = true, stopAfterIfIdle = !alreadyRunning)
                return if (alreadyRunning) START_STICKY else START_NOT_STICKY
            }
            ACTION_RESTART -> {
                startForegroundCompat("Restarting ThorMCP server...")
                serviceScope.launch {
                    stopKtorOnly()
                    startServerInternal()
                }
                return START_STICKY
            }
            ACTION_START -> {
                startForegroundCompat("Starting ThorMCP server...")
                if (ktorHost == null) {
                    serviceScope.launch {
                        startServerInternal()
                    }
                }
                return START_STICKY
            }
            else -> return START_STICKY
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopServerAndSelf()
    }

    override fun onDestroy() {
        releaseLocks()
        monitorJob?.cancel()
        periodicIndexJob?.cancel()
        settingsWatchJob?.cancel()
        val hostToStop = ktorHost
        ktorHost = null
        mcpServer = null
        if (hostToStop != null) {
            kotlinx.coroutines.runBlocking {
                hostToStop.stop()
            }
        }
        val app = application as ThorMcpApplication
        app.container.runtimeState.updateServerStatus {
            it.copy(isRunning = false, activeSessions = 0, startedAtMs = null)
        }
        requestTileRefresh()
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun startServerInternal() {
        val app = application as ThorMcpApplication
        val container = app.container
        runCatching { container.settingsRepository.ensureDeviceIdentityInitialized() }
        val settings = container.settingsRepository.getCurrentSettings()
        currentSettings = settings

        val lanIp = NetworkUtils.getLocalWifiIpv4Address(this)
        try {
            val server = container.mcpServerBuilder.build(settings)
            val host = KtorMcpHost(
                mcpServer = server,
                gameDao = container.database.gameDao(),
                snapshotProvider = {
                    val currentLan = NetworkUtils.getLocalWifiIpv4Address(this@McpForegroundService)
                    container.syncSnapshotBuilder.buildSnapshot(currentLan)
                },
                deviceIdentityProvider = {
                    currentSettings.deviceId to currentSettings.deviceName
                },
            )
            host.start(settings) { currentSettings.bearerToken }

            mcpServer = server
            ktorHost = host

            if (settings.keepWakeAndWifiLock) {
                acquireLocks()
            } else {
                releaseLocks()
            }

            container.runtimeState.updateServerStatus {
                it.copy(
                    isRunning = true,
                    bindHost = settings.bindAddress,
                    port = settings.port,
                    lanIp = lanIp,
                    activeSessions = 0,
                    startedAtMs = System.currentTimeMillis(),
                    bearerAuthEnabled = settings.bearerToken.isNotBlank(),
                    launchToolEnabled = settings.allowLaunchTool,
                    rommConfigured = settings.isRommConfigured,
                    igdbConfigured = settings.isIgdbConfigured,
                    errorMessage = null,
                )
            }
            requestTileRefresh()

            updateNotification(settings, lanIp, container.database.gameDao().getTotalCount())
            startWatchers(settings)

            if (Environment.isExternalStorageManager()) {
                runCatching { container.libraryIndexer.indexLibrary(forceFull = false) }
                val updatedCount = runCatching { container.database.gameDao().getTotalCount() }.getOrDefault(0)
                updateNotification(settings, lanIp, updatedCount)
                autoPushToHubIfEnabled(container, lanIp)
            }
        } catch (t: Throwable) {
            releaseLocks()
            container.runtimeState.updateServerStatus {
                it.copy(
                    isRunning = false,
                    activeSessions = 0,
                    startedAtMs = null,
                    errorMessage = t.message ?: "Failed to start MCP server",
                )
            }
            requestTileRefresh()
            stopSelf()
        }
    }

    private fun startWatchers(initialSettings: AppSettings) {
        val container = (application as ThorMcpApplication).container

        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            while (isActive) {
                delay(3_000L)
                val lanIp = NetworkUtils.getLocalWifiIpv4Address(this@McpForegroundService)
                val sessions = ktorHost?.activeSessionCount() ?: 0
                val latest = currentSettings
                container.runtimeState.updateServerStatus {
                    it.copy(
                        lanIp = lanIp,
                        activeSessions = sessions,
                        bearerAuthEnabled = latest.bearerToken.isNotBlank(),
                        launchToolEnabled = latest.allowLaunchTool,
                        rommConfigured = latest.isRommConfigured,
                        igdbConfigured = latest.isIgdbConfigured,
                    )
                }
            }
        }

        periodicIndexJob?.cancel()
        if (initialSettings.periodicReindexEnabled) {
            periodicIndexJob = serviceScope.launch {
                while (isActive) {
                    delay(30 * 60 * 1000L)
                    if (Environment.isExternalStorageManager()) {
                        val currentLan = NetworkUtils.getLocalWifiIpv4Address(this@McpForegroundService)
                        runCatching { container.libraryIndexer.indexLibrary(forceFull = false) }
                        val games = runCatching { container.database.gameDao().getTotalCount() }.getOrDefault(0)
                        updateNotification(
                            currentSettings,
                            currentLan,
                            games,
                        )
                        autoPushToHubIfEnabled(container, currentLan)
                    }
                }
            }
        }

        settingsWatchJob?.cancel()
        settingsWatchJob = serviceScope.launch {
            container.settingsRepository.settingsFlow
                .distinctUntilChanged()
                .collect { updated ->
                    val previous = currentSettings
                    currentSettings = updated

                    if (updated.keepWakeAndWifiLock) {
                        acquireLocks()
                    } else {
                        releaseLocks()
                    }

                    mcpServer?.let { server ->
                        if (updated.allowLaunchTool != previous.allowLaunchTool ||
                            updated.isRommConfigured != previous.isRommConfigured
                        ) {
                            container.mcpServerBuilder.syncDynamicTools(server, updated)
                        }
                    }

                    if (updated.periodicReindexEnabled != previous.periodicReindexEnabled) {
                        periodicIndexJob?.cancel()
                        if (updated.periodicReindexEnabled) {
                            periodicIndexJob = serviceScope.launch {
                                while (isActive) {
                                    delay(30 * 60 * 1000L)
                                    if (Environment.isExternalStorageManager()) {
                                        val currentLan = NetworkUtils.getLocalWifiIpv4Address(this@McpForegroundService)
                                        runCatching { container.libraryIndexer.indexLibrary(forceFull = false) }
                                        autoPushToHubIfEnabled(container, currentLan)
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }

    private fun triggerReindex(forceFull: Boolean, stopAfterIfIdle: Boolean = false) {
        val container = (application as ThorMcpApplication).container
        serviceScope.launch {
            try {
                if (!Environment.isExternalStorageManager()) {
                    container.runtimeState.updateIndexing(
                        isIndexing = false,
                        message = "All Files Access permission not granted.",
                    )
                    return@launch
                }
                val currentLan = NetworkUtils.getLocalWifiIpv4Address(this@McpForegroundService)
                runCatching { container.libraryIndexer.indexLibrary(forceFull = forceFull) }
                val count = runCatching { container.database.gameDao().getTotalCount() }.getOrDefault(0)
                if (!stopAfterIfIdle) {
                    updateNotification(
                        currentSettings,
                        currentLan,
                        count,
                    )
                }
                autoPushToHubIfEnabled(container, currentLan)
            } finally {
                if (stopAfterIfIdle && ktorHost == null) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private suspend fun autoPushToHubIfEnabled(
        container: com.thormcp.app.AppContainer,
        lanIp: String?,
    ) {
        val latest = runCatching { container.settingsRepository.getCurrentSettings() }
            .getOrDefault(currentSettings)
        if (latest.isHubSyncConfigured && latest.autoSyncToHub) {
            runCatching { container.hubSyncClient.pushSnapshot(lanIp = lanIp, force = false) }
        }
    }

    private suspend fun stopKtorOnly() {
        monitorJob?.cancel()
        periodicIndexJob?.cancel()
        settingsWatchJob?.cancel()
        ktorHost?.stop()
        ktorHost = null
        mcpServer = null
    }

    private fun stopServerAndSelf() {
        serviceScope.launch {
            stopKtorOnly()
            releaseLocks()
            val container = (application as ThorMcpApplication).container
            container.runtimeState.updateServerStatus {
                it.copy(isRunning = false, activeSessions = 0, startedAtMs = null)
            }
            requestTileRefresh()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun acquireLocks() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ThorMCP::ServerWakeLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } else if (wakeLock?.isHeld == false) {
            wakeLock?.acquire()
        }

        if (wifiLock == null) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifiLock = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "ThorMCP::WifiLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } else if (wifiLock?.isHeld == false) {
            wifiLock?.acquire()
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
    }

    private fun startForegroundCompat(statusText: String) {
        val notification = buildNotification(statusText)
        startForeground(
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    private fun updateNotification(settings: AppSettings, lanIp: String?, gameCount: Int) {
        val endpoint = if (settings.bindToLan && !lanIp.isNullOrBlank()) {
            "http://$lanIp:${settings.port}/mcp"
        } else {
            "http://127.0.0.1:${settings.port}/mcp"
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(
            NOTIFICATION_ID,
            buildNotification("$endpoint • $gameCount games indexed"),
        )
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, McpForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val reindexIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, McpForegroundService::class.java).apply { action = ACTION_REINDEX },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_thormcp)
            .setColor(0xFF38BDF8.toInt())
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentTitle("ThorMCP Server Running")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(R.drawable.ic_action_stop, "Stop Server", stopIntent)
            .addAction(R.drawable.ic_action_reindex, "Re-index Library", reindexIntent)
            .build()
    }

    private fun requestTileRefresh() {
        runCatching {
            TileService.requestListeningState(
                this,
                ComponentName(this, ThorMcpTileService::class.java),
            )
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "thormcp_server_channel"
        const val NOTIFICATION_ID = 8765

        const val ACTION_START = "com.thormcp.app.action.START"
        const val ACTION_STOP = "com.thormcp.app.action.STOP"
        const val ACTION_REINDEX = "com.thormcp.app.action.REINDEX"
        const val ACTION_RESTART = "com.thormcp.app.action.RESTART"

        fun start(context: Context) {
            val intent = Intent(context, McpForegroundService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, McpForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun reindex(context: Context) {
            val intent = Intent(context, McpForegroundService::class.java).apply {
                action = ACTION_REINDEX
            }
            context.startForegroundService(intent)
        }

        fun restart(context: Context) {
            val intent = Intent(context, McpForegroundService::class.java).apply {
                action = ACTION_RESTART
            }
            context.startForegroundService(intent)
        }
    }
}
