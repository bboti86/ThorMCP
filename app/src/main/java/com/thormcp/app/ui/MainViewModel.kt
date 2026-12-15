package com.thormcp.app.ui

import android.app.Application
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thormcp.app.ThorMcpApplication
import com.thormcp.app.data.db.FtsQuerySanitizer
import com.thormcp.app.data.db.GameEntity
import com.thormcp.app.data.db.PlatformStatRow
import com.thormcp.app.data.prefs.AppSettings
import com.thormcp.app.emulators.EmulatorSnapshot
import com.thormcp.app.emulators.InstalledEmulator
import com.thormcp.app.mcp.HubSyncStatusSnapshot
import com.thormcp.app.mcp.IndexStatusSnapshot
import com.thormcp.app.mcp.ServerStatusSnapshot
import com.thormcp.app.mcp.ToolCallLogEntry
import com.thormcp.app.service.McpForegroundService
import com.thormcp.app.service.NetworkUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.security.SecureRandom

sealed interface ConnectionTestState {
    data object Idle : ConnectionTestState
    data object Testing : ConnectionTestState
    data class Success(val message: String) : ConnectionTestState
    data class Failure(val message: String) : ConnectionTestState
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as ThorMcpApplication).container
    private val gameDao = container.database.gameDao()

    val serverStatus: StateFlow<ServerStatusSnapshot> = container.runtimeState.serverStatus
    val indexStatus: StateFlow<IndexStatusSnapshot> = container.runtimeState.indexStatus
    val hubSyncStatus: StateFlow<HubSyncStatusSnapshot> = container.runtimeState.hubSyncStatus
    val recentLogs: StateFlow<List<ToolCallLogEntry>> = container.runtimeState.recentLogs

    val settings: StateFlow<AppSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val platformStats: StateFlow<List<PlatformStatRow>> = gameDao.observePlatformStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalGamesCount: StateFlow<Int> = gameDao.observeTotalCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val playedGamesCount: StateFlow<Int> = gameDao.observePlayedCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val totalStorageBytes: StateFlow<Long> = gameDao.observeTotalStorageBytes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    private val _hasAllFilesAccess = MutableStateFlow(Environment.isExternalStorageManager())
    val hasAllFilesAccess: StateFlow<Boolean> = _hasAllFilesAccess.asStateFlow()

    private val _hasOverlayPermission = MutableStateFlow(Settings.canDrawOverlays(application))
    val hasOverlayPermission: StateFlow<Boolean> = _hasOverlayPermission.asStateFlow()

    private val _lanIpAddress = MutableStateFlow<String?>(null)
    val lanIpAddress: StateFlow<String?> = _lanIpAddress.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedPlatformFilter = MutableStateFlow<String?>(null)
    val selectedPlatformFilter: StateFlow<String?> = _selectedPlatformFilter.asStateFlow()

    private val _emulatorSnapshot = MutableStateFlow<EmulatorSnapshot?>(null)
    val emulatorSnapshot: StateFlow<EmulatorSnapshot?> = _emulatorSnapshot.asStateFlow()

    private val _igdbTestState = MutableStateFlow<ConnectionTestState>(ConnectionTestState.Idle)
    val igdbTestState: StateFlow<ConnectionTestState> = _igdbTestState.asStateFlow()

    private val _rommTestState = MutableStateFlow<ConnectionTestState>(ConnectionTestState.Idle)
    val rommTestState: StateFlow<ConnectionTestState> = _rommTestState.asStateFlow()

    private val _hubTestState = MutableStateFlow<ConnectionTestState>(ConnectionTestState.Idle)
    val hubTestState: StateFlow<ConnectionTestState> = _hubTestState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val filteredGames: StateFlow<List<GameEntity>> = combine(
        _searchQuery,
        _selectedPlatformFilter,
        indexStatus,
        totalGamesCount,
    ) { query, filter, _, _ ->
        query to filter
    }.flatMapLatest { (query, filter) ->
        flow {
            val rawQuery = query.trim().takeIf { it.isNotEmpty() }
            val hasSaveOnly = if (filter == FILTER_PLAYED) true else null
            val platformFilter = if (filter != null && filter != FILTER_PLAYED) filter else null

            val fts = FtsQuerySanitizer.toPrefixMatchQuery(rawQuery)
            val rows = if (fts != null) {
                val ftsMatches = gameDao.searchFts(fts, platformFilter, null, hasSaveOnly, 200)
                if (ftsMatches.isNotEmpty()) {
                    ftsMatches
                } else {
                    gameDao.searchFiltered(rawQuery, platformFilter, null, hasSaveOnly, 200)
                }
            } else {
                gameDao.searchFiltered(rawQuery, platformFilter, null, hasSaveOnly, 200)
            }
            emit(rows)
        }.flowOn(Dispatchers.IO)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            runCatching { container.settingsRepository.ensureDeviceIdentityInitialized() }
        }
        refreshEnvironmentState()
        refreshEmulators()
    }

    fun refreshEnvironmentState() {
        val app = getApplication<Application>()
        _hasAllFilesAccess.value = Environment.isExternalStorageManager()
        _hasOverlayPermission.value = Settings.canDrawOverlays(app)
        _lanIpAddress.value = NetworkUtils.getLocalWifiIpv4Address(app)
    }

    fun setAppInForeground(inForeground: Boolean) {
        container.runtimeState.setAppInForeground(inForeground)
    }

    fun refreshEmulators() {
        viewModelScope.launch {
            _emulatorSnapshot.value = runCatching {
                container.emulatorDetector.getSnapshot()
            }.getOrNull()
        }
    }

    fun toggleServer(enable: Boolean) {
        val app = getApplication<Application>()
        if (enable) {
            McpForegroundService.start(app)
        } else {
            McpForegroundService.stop(app)
        }
    }

    fun restartServerIfRunning() {
        if (serverStatus.value.isRunning) {
            McpForegroundService.restart(getApplication())
        }
    }

    fun triggerReindex(forceFull: Boolean = false) {
        if (!Environment.isExternalStorageManager()) {
            _messages.tryEmit("Grant All Files Access permission first so ThorMCP can scan ROMs.")
            return
        }
        viewModelScope.launch {
            runCatching {
                val summary = container.libraryIndexer.indexLibrary(forceFull = forceFull)
                _messages.tryEmit(
                    "Indexed ${summary.totalGames} games in ${summary.durationMs}ms",
                )
                val latest = container.settingsRepository.getCurrentSettings()
                if (latest.isHubSyncConfigured && latest.autoSyncToHub) {
                    val lanIp = NetworkUtils.getLocalWifiIpv4Address(getApplication())
                    container.hubSyncClient.pushSnapshot(lanIp = lanIp, force = false)
                }
            }.onFailure { err ->
                _messages.tryEmit("Index failed: ${err.message ?: "unknown error"}")
            }
        }
    }

    fun testHubConnection(hubBaseUrl: String, hubApiToken: String) {
        viewModelScope.launch {
            _hubTestState.value = ConnectionTestState.Testing
            val result = container.hubSyncClient.testConnection(hubBaseUrl, hubApiToken)
            _hubTestState.value = result.fold(
                onSuccess = { ConnectionTestState.Success(it) },
                onFailure = { ConnectionTestState.Failure(it.message ?: "Hub connection failed") },
            )
        }
    }

    fun syncToHubNow(force: Boolean = true) {
        viewModelScope.launch {
            val lanIp = NetworkUtils.getLocalWifiIpv4Address(getApplication())
            val result = container.hubSyncClient.pushSnapshot(lanIp = lanIp, force = force)
            result.fold(
                onSuccess = { _messages.tryEmit(it.message) },
                onFailure = { _messages.tryEmit("Hub sync failed: ${it.message ?: "unknown error"}") },
            )
        }
    }

    fun clearLogs() {
        container.runtimeState.clearLogs()
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setPlatformFilter(filter: String?) {
        _selectedPlatformFilter.value = filter
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            container.settingsRepository.update(transform)
        }
    }

    fun generateBearerToken() {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        val token = bytes.joinToString("") { "%02x".format(it) }
        updateSettings { it.copy(bearerToken = token) }
    }

    fun testIgdbConnection(clientId: String, clientSecret: String) {
        viewModelScope.launch {
            _igdbTestState.value = ConnectionTestState.Testing
            val result = container.igdbClient.testConnection(clientId, clientSecret)
            _igdbTestState.value = result.fold(
                onSuccess = { ConnectionTestState.Success(it) },
                onFailure = { ConnectionTestState.Failure(it.message ?: "IGDB connection failed") },
            )
        }
    }

    fun testRommConnection(
        baseUrl: String,
        username: String,
        password: String,
        apiToken: String,
    ) {
        viewModelScope.launch {
            _rommTestState.value = ConnectionTestState.Testing
            val result = container.rommClient.testConnection(baseUrl, username, password, apiToken)
            _rommTestState.value = result.fold(
                onSuccess = { ConnectionTestState.Success(it) },
                onFailure = { ConnectionTestState.Failure(it.message ?: "RomM connection failed") },
            )
        }
    }

    suspend fun compatibleEmulatorsFor(platform: String): List<InstalledEmulator> =
        runCatching { container.emulatorDetector.findCompatibleEmulators(platform) }
            .getOrDefault(emptyList())

    fun launchGame(game: GameEntity, emulatorPackage: String? = null) {
        viewModelScope.launch {
            val result = container.gameLauncher.launchGame(game, emulatorPackage)
            _messages.tryEmit(result.message)
        }
    }

    fun resolveTreeUriToPath(treeUri: Uri): String? {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        val parts = docId.split(':', limit = 2)
        val volume = parts.firstOrNull().orEmpty()
        val relative = parts.getOrNull(1)?.trimStart('/') ?: ""
        return when {
            volume.equals("primary", ignoreCase = true) -> {
                val base = Environment.getExternalStorageDirectory().absolutePath
                if (relative.isEmpty()) base else "$base/$relative"
            }
            volume.isNotEmpty() -> {
                if (relative.isEmpty()) "/storage/$volume" else "/storage/$volume/$relative"
            }
            else -> null
        }
    }

    companion object {
        const val FILTER_PLAYED = "__PLAYED__"
    }
}
