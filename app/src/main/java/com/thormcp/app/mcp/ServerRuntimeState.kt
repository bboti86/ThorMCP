package com.thormcp.app.mcp

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

data class ServerStatusSnapshot(
    val isRunning: Boolean = false,
    val bindHost: String = "0.0.0.0",
    val port: Int = 8765,
    val lanIp: String? = null,
    val activeSessions: Int = 0,
    val startedAtMs: Long? = null,
    val bearerAuthEnabled: Boolean = false,
    val launchToolEnabled: Boolean = true,
    val rommConfigured: Boolean = false,
    val igdbConfigured: Boolean = false,
    val errorMessage: String? = null,
)

data class IndexStatusSnapshot(
    val isIndexing: Boolean = false,
    val lastIndexedAt: Long? = null,
    val lastDurationMs: Long? = null,
    val message: String = "Not indexed yet",
)

data class ToolCallLogEntry(
    val id: Long,
    val timestampMs: Long,
    val toolOrResourceName: String,
    val argumentsSummary: String,
    val durationMs: Long,
    val success: Boolean,
    val resultSummary: String,
)

data class HubSyncStatusSnapshot(
    val isSyncing: Boolean = false,
    val lastSyncedAt: Long? = null,
    val lastPushedHash: String? = null,
    val lastGameCount: Int = 0,
    val lastMessage: String = "Not synced yet",
    val lastError: String? = null,
)

class ServerRuntimeState {
    private val logIdCounter = AtomicLong(0L)

    private val _serverStatus = MutableStateFlow(ServerStatusSnapshot())
    val serverStatus: StateFlow<ServerStatusSnapshot> = _serverStatus.asStateFlow()

    private val _indexStatus = MutableStateFlow(IndexStatusSnapshot())
    val indexStatus: StateFlow<IndexStatusSnapshot> = _indexStatus.asStateFlow()

    private val _hubSyncStatus = MutableStateFlow(HubSyncStatusSnapshot())
    val hubSyncStatus: StateFlow<HubSyncStatusSnapshot> = _hubSyncStatus.asStateFlow()

    private val _recentLogs = MutableStateFlow<List<ToolCallLogEntry>>(emptyList())
    val recentLogs: StateFlow<List<ToolCallLogEntry>> = _recentLogs.asStateFlow()

    private val _isAppInForeground = MutableStateFlow(false)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    fun setAppInForeground(inForeground: Boolean) {
        _isAppInForeground.value = inForeground
    }

    fun updateServerStatus(transform: (ServerStatusSnapshot) -> ServerStatusSnapshot) {
        _serverStatus.update(transform)
    }

    fun updateIndexing(
        isIndexing: Boolean,
        lastIndexedAt: Long? = null,
        lastDurationMs: Long? = null,
        message: String,
    ) {
        _indexStatus.update { prev ->
            prev.copy(
                isIndexing = isIndexing,
                lastIndexedAt = lastIndexedAt ?: prev.lastIndexedAt,
                lastDurationMs = lastDurationMs ?: prev.lastDurationMs,
                message = message,
            )
        }
    }

    fun updateHubSync(transform: (HubSyncStatusSnapshot) -> HubSyncStatusSnapshot) {
        _hubSyncStatus.update(transform)
    }

    fun recordToolCall(
        name: String,
        argumentsSummary: String,
        durationMs: Long,
        success: Boolean,
        resultSummary: String,
    ) {
        val entry = ToolCallLogEntry(
            id = logIdCounter.incrementAndGet(),
            timestampMs = System.currentTimeMillis(),
            toolOrResourceName = name,
            argumentsSummary = argumentsSummary.take(180),
            durationMs = durationMs,
            success = success,
            resultSummary = resultSummary.take(200),
        )
        _recentLogs.update { current ->
            (listOf(entry) + current).take(50)
        }
    }

    fun clearLogs() {
        _recentLogs.value = emptyList()
    }
}
