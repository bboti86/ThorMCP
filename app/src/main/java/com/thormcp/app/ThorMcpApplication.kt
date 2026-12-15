package com.thormcp.app

import android.app.Application
import android.content.Context
import com.thormcp.app.data.db.ThorDatabase
import com.thormcp.app.data.prefs.SettingsRepository
import com.thormcp.app.emulators.EmulatorDetector
import com.thormcp.app.emulators.GameLauncher
import com.thormcp.app.external.IgdbClient
import com.thormcp.app.external.RommClient
import com.thormcp.app.indexer.LibraryIndexer
import com.thormcp.app.indexer.SaveStateScanner
import com.thormcp.app.mcp.ServerRuntimeState
import com.thormcp.app.mcp.ThorMcpServerBuilder
import com.thormcp.app.sync.HubSyncClient
import com.thormcp.app.sync.SyncSnapshotBuilder

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: ThorDatabase by lazy { ThorDatabase.create(appContext) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val runtimeState: ServerRuntimeState by lazy { ServerRuntimeState() }
    val saveStateScanner: SaveStateScanner by lazy { SaveStateScanner() }

    val libraryIndexer: LibraryIndexer by lazy {
        LibraryIndexer(
            gameDao = database.gameDao(),
            directoryStateDao = database.directoryStateDao(),
            settingsRepository = settingsRepository,
            saveStateScanner = saveStateScanner,
            runtimeState = runtimeState,
        )
    }

    val emulatorDetector: EmulatorDetector by lazy {
        EmulatorDetector(
            context = appContext,
            settingsRepository = settingsRepository,
        )
    }

    val gameLauncher: GameLauncher by lazy {
        GameLauncher(
            context = appContext,
            emulatorDetector = emulatorDetector,
            settingsRepository = settingsRepository,
            isAppInForeground = { runtimeState.isAppInForeground.value },
        )
    }

    val igdbClient: IgdbClient by lazy { IgdbClient() }
    val rommClient: RommClient by lazy { RommClient() }

    val syncSnapshotBuilder: SyncSnapshotBuilder by lazy {
        SyncSnapshotBuilder(
            gameDao = database.gameDao(),
            emulatorDetector = emulatorDetector,
            settingsProvider = settingsRepository,
        )
    }

    val hubSyncClient: HubSyncClient by lazy {
        HubSyncClient(
            snapshotBuilder = syncSnapshotBuilder,
            settingsProvider = settingsRepository,
            runtimeState = runtimeState,
        )
    }

    val mcpServerBuilder: ThorMcpServerBuilder by lazy {
        ThorMcpServerBuilder(
            gameDao = database.gameDao(),
            settingsRepository = settingsRepository,
            emulatorDetector = emulatorDetector,
            gameLauncher = gameLauncher,
            igdbClient = igdbClient,
            rommClient = rommClient,
            runtimeState = runtimeState,
        )
    }
}

class ThorMcpApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
