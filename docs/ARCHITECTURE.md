# ThorMCP Technical Architecture & Development Guide

> Technical architecture, local build/testing workflows, and CI/CD maintainer documentation for **ThorMCP v0.2.0** (`com.thormcp.app`, `versionCode = 2000`).  
> Looking to install, configure, or connect an AI client on your handheld? See the **[End-User Guide](../README.md)**.

---

## 1. System Overview

ThorMCP hosts an embedded Ktor CIO HTTP/SSE MCP server and snapshot export API inside a sticky Android `ForegroundService` (`dataSync`), backed by a Room SQLite + FTS4 local library index, Jetpack DataStore preferences, `PackageManager` emulator/frontend discovery, BAL-safe Android intent launching, outbound Ktor OkHttp API clients for IGDB v4 and RomM, and gzipped delta synchronization to **[ThorMCP-Hub](https://github.com/bboti86/ThorMCP-Hub)** for 24/7 multi-device offline querying.

```mermaid
flowchart TD
    Clients["MCP Clients (Antigravity, Claude Code, Cursor, On-Device)"] -->|Streamable HTTP /mcp, Legacy /sse, GET /health| KtorHost["KtorMcpHost (Ktor CIO + CORS + ThorBearerAuth)"]
    Hub["ThorMCP-Hub (Multi-Device Homelab Docker Companion)"] -->|GET /api/sync/snapshot ETag+gzip & Launch Proxy /mcp| KtorHost
    SyncClient["HubSyncClient + SyncSnapshotBuilder (schema_version=1)"] -->|POST /api/sync/push gzip| Hub
    KtorHost --> McpSdk["ThorMcpServerBuilder (MCP Kotlin SDK 0.16.0)"]

    App["ThorMcpApplication (AppContainer Lazy DI)"] --> Service["McpForegroundService (WakeLock + WifiLock + Watchers)"]
    Tile["ThorMcpTileService (Quick Settings)"] --> Service
    Boot["BootCompletedReceiver (BOOT_COMPLETED)"] --> Service
    UI["Jetpack Compose UI (MainActivity + MainViewModel)"] --> Service
    UI --> App
    UI -->|onResume / onPause Foreground State| State["ServerRuntimeState (StateFlows + 50-entry Log)"]

    Service --> KtorHost
    Service --> McpSdk
    Service -->|Post-Index Auto-Push| SyncClient
    SyncClient --> DB["ThorDatabase (Room + FTS4 + DirectoryState)"]
    SyncClient --> Detector["EmulatorDetector (EmulatorLookup + PackageInspector)"]
    SyncClient --> State
    McpSdk --> State
    McpSdk --> DB
    McpSdk --> Detector
    McpSdk --> Launcher["GameLauncher (LaunchPlatformBridge + thormcp_launch_channel)"]
    McpSdk --> Matcher["OwnershipMatcher (Platform + Token-Set Index)"]
    McpSdk --> External["IgdbClient (Twitch OAuth) + RommClient"]
    Matcher --> DB
    Matcher --> External

    Indexer["LibraryIndexer (Mutex + IO Dispatcher)"] --> Bundles["GameBundleParsers (SFO, PKG, WiiU XML, Switch Filter)"]
    Indexer --> Parsers["Parsers: GamelistXml, Pegasus, Json, RetroArch LPL, Normalizer"]
    Indexer --> Assets["AssetFileIndex (One-Pass Artwork & Manual Index)"]
    Indexer --> Saves["SaveStateScanner (Saves & States)"]
    Indexer --> DB
    Service -->|Startup + 30m Periodic + Manual Trigger| Indexer
    Prefs["SettingsRepository : SettingsProvider (DataStore)"] --> Service
    Prefs --> Indexer
    Prefs --> Detector
    Prefs --> Launcher
    Prefs --> SyncClient
    Prefs --> McpSdk
```

---

## 2. Build Toolchain, Targets & Dependency Stack

Defined in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml) and [`app/build.gradle.kts`](../app/build.gradle.kts):

| Component | Version / Configuration | Notes |
|---|---|---|
| **Android SDK** | `minSdk = 33`, `targetSdk = 35`, `compileSdk = 36` | Targets Android 13+ storage, package visibility, notification, and BAL APIs |
| **Java / Kotlin Toolchain** | Kotlin `2.4.21`, KSP `2.3.15`, `JvmTarget.JVM_17` | CI builds run on Temurin JDK 21; local builds require JDK 17+ |
| **Build System** | Gradle `8.14.4`, AGP `8.13.2` | Dynamic `-PversionName` & `-PversionCode` overrides (`0.2.0` / `2000` default) |
| **UI Stack** | Jetpack Compose BOM `2026.03.00`, Material 3, Icons Extended, `core-splashscreen` `1.2.0`, `activity-compose` `1.12.4`, Lifecycle `2.10.0` | Dark-first OLED Material 3 theme; debug builds add `.debug` applicationId suffix |
| **MCP SDK** | `io.modelcontextprotocol:kotlin-sdk-server:0.16.0` | Official Kotlin MCP Server SDK |
| **HTTP Server & Client** | Ktor `3.5.2` (`ktor-server-cio`, `sse`, `cors`, `content-negotiation`, `kotlinx-json`, `ktor-client-okhttp`) | Embedded CIO engine for low memory overhead |
| **Persistence** | Room `2.8.5` (Runtime + KTX + KSP), DataStore Preferences `1.3.0` | SQLite with FTS4 full-text search + atomic incremental upsert/delete |
| **Serialization & Async** | `kotlinx-coroutines-android` `1.11.0`, `kotlinx-serialization-json` `1.11.0`, `slf4j-simple` `2.0.17` | Lenient JSON parsing for third-party APIs and metadata files |

### Dependency Injection & Pure-JVM Testability Boundaries

ThorMCP avoids reflection-based DI frameworks in favor of a manual lazy singleton container [`AppContainer`](../app/src/main/java/com/thormcp/app/ThorMcpApplication.kt) instantiated in `ThorMcpApplication.onCreate()`. Both `MainViewModel` and `McpForegroundService` share the same singleton instances.

To enable fast pure-JVM JUnit tests without Robolectric or `android.jar` framework mocking, Android OS entry points sit behind lightweight interfaces:

- [`SettingsProvider`](../app/src/main/java/com/thormcp/app/data/prefs/AppSettings.kt) (`SettingsRepository` implementation in production)
- [`EmulatorLookup`](../app/src/main/java/com/thormcp/app/emulators/EmulatorDetector.kt) & [`PackageInspector`](../app/src/main/java/com/thormcp/app/emulators/EmulatorDetector.kt) (`AndroidPackageInspector` in production)
- [`LaunchPlatformBridge`](../app/src/main/java/com/thormcp/app/emulators/GameLauncher.kt) (`AndroidLaunchPlatformBridge` in production)

---

## 3. Package & Component Map

| Package | Key Classes | Responsibility |
|---|---|---|
| `com.thormcp.app` | `ThorMcpApplication`, `AppContainer` | App lifecycle and manual lazy DI graph |
| `com.thormcp.app.data.db` | `ThorDatabase`, `GameEntity`, `GameFtsEntity`, `DirectoryStateEntity`, `GameDao`, `DirectoryStateDao`, `FtsQuerySanitizer` | Room SQLite schema, FTS4 search, SQLite `CASE` sorting, `getAllGames()` export, directory/asset/playlist/meta snapshot state |
| `com.thormcp.app.data.prefs` | `SettingsProvider`, `AppSettings`, `DeviceIdentityDefaults`, `SettingsRepository` | Jetpack DataStore persistence, unique device identity generation, Hub sync & external integration credentials |
| `com.thormcp.app.indexer` | `LibraryIndexer`, `PlatformCatalog`, `GameBundleParsers`, `GamelistXmlParser`, `PegasusMetadataParser`, `JsonMetadataParser`, `RetroArchPlaylistParser`, `RomFilenameNormalizer`, `SaveStateScanner` | Strict 39-platform catalog, bundle collapsing, Switch update/DLC filtering, PKG/SFO/meta.xml parsing, multi-file `.cue`/`.m3u` disk sizing, `AssetFileIndex`, save scanning |
| `com.thormcp.app.emulators` | `EmulatorCatalog`, `EmulatorLookup`, `EmulatorDetector`, `PackageInspector`, `GameLauncher`, `LaunchPlatformBridge` | 72 built-in packages, RetroArch core discovery, BAL-aware launching & notification fallback |
| `com.thormcp.app.external` | `IgdbClient`, `RommClient` | Twitch OAuth2 token caching, IGDB APICalypse queries (with `platformIds`), RomM REST client |
| `com.thormcp.app.sync` | `SyncSnapshotBuilder`, `SyncSnapshotPayload`, `HubSyncClient` ([`SyncSnapshotModels.kt`](../app/src/main/java/com/thormcp/app/sync/SyncSnapshotModels.kt), [`HubSyncClient.kt`](../app/src/main/java/com/thormcp/app/sync/HubSyncClient.kt)) | Canonical `schema_version = 1` multi-device snapshot building, deterministic SHA-256 hash dedup, gzipped push sync, Hub ping check |
| `com.thormcp.app.mcp` | `KtorMcpHost`, `ThorMcpServerBuilder`, `OwnershipMatcher`, `ServerRuntimeState` | Ktor CIO hosting, constant-time Bearer auth/CORS, `GET /api/sync/snapshot` ETag/gzip export, 6 MCP tools, 2 MCP resources, platform/token-set ownership matching, foreground & sync telemetry |
| `com.thormcp.app.service` | `McpForegroundService`, `ThorMcpTileService`, `BootCompletedReceiver`, `NetworkUtils` | Persistent background lifecycle, WakeLock/WifiLock, Quick Settings Tile, boot auto-start, post-index auto-sync |
| `com.thormcp.app.ui` | `MainActivity`, `MainViewModel`, `DashboardScreen`, `LibraryScreen`, `SettingsScreen`, `ThorComponents`, `Theme` | 3-tab OLED Compose UI, overlay/storage banners, Home Hub Sync controls & status badges, cover art LRU cache, client JSON config generator |

---

## 4. MCP Server & Transport Architecture

Implemented in [`KtorMcpHost.kt`](../app/src/main/java/com/thormcp/app/mcp/KtorMcpHost.kt) and [`ThorMcpServerBuilder.kt`](../app/src/main/java/com/thormcp/app/mcp/ThorMcpServerBuilder.kt).

### Embedded HTTP / SSE Hosting

`KtorMcpHost` runs an embedded Ktor `CIO` engine bound to either `0.0.0.0` (`bindToLan = true`) or `127.0.0.1` (`bindToLan = false`), defaulting to port `8765`:

- **Streamable HTTP (`POST` / `GET` / `DELETE /mcp`):** Wired via `mcpStreamableHttp(...)` with `sseHeartbeatConfig { period = 15.seconds }`, `sessionIdleTimeout = 30.minutes`, `maxSessions = 64`, and `enableDnsRebindingProtection = !bindToLan` so LAN connections from remote clients succeed when LAN mode is enabled. Note: `mcpStreamableHttp` installs Ktor `ContentNegotiation` and `SSE` automatically, so manual installation of `ContentNegotiation` is omitted to avoid duplicate plugin conflicts.
- **Legacy HTTP + SSE (`/sse`):** Wired via `route("/sse") { mcp(...) }` for older mobile or desktop clients requiring legacy SSE.
- **Health Endpoint (`GET /health`):** Unauthenticated JSON summary reporting `status`, `server`, `version`, `device_id`, `device_name`, `indexed_games`, `active_sessions`, and `auth_required`.
- **Snapshot Export (`GET /api/sync/snapshot`):** Authenticated JSON endpoint (`schema_version = 1`) consumed by **[ThorMCP-Hub](https://github.com/bboti86/ThorMCP-Hub)** during on-demand or periodic pull syncs. Emits strong `ETag: "<snapshot_hash>"`, honors `If-None-Match` (`304 Not Modified`), and gzip-compresses responses when `Accept-Encoding: gzip` is present.

### Authentication & CORS

- **Bearer Token Middleware (`ThorBearerAuth` plugin):** Intercepts `/mcp`, `/mcp/*`, `/sse`, `/sse/*`, `/api/sync`, and `/api/sync/*` (bypassing `HTTP OPTIONS` preflight requests and `/health`). When a non-blank `bearerToken` is set, compares the `Authorization: Bearer <token>` header against the live token using constant-time `MessageDigest.isEqual` over UTF-8 bytes; rejects invalid requests with `401 Unauthorized` and `WWW-Authenticate: Bearer realm="ThorMCP"`.
- **CORS (`CORS` plugin):** Allows `OPTIONS`, `GET`, `POST`, `DELETE`, `anyHost()`, non-simple content types, and explicitly permits/exposes `Authorization`, `If-None-Match`, `Mcp-Session-Id`, `Mcp-Protocol-Version`, and `ETag`.

### Home Hub Sync Wire Contract (`schema_version = 1`)

Implemented in [`SyncSnapshotModels.kt`](../app/src/main/java/com/thormcp/app/sync/SyncSnapshotModels.kt), [`HubSyncClient.kt`](../app/src/main/java/com/thormcp/app/sync/HubSyncClient.kt), and [`KtorMcpHost.kt`](../app/src/main/java/com/thormcp/app/mcp/KtorMcpHost.kt) to synchronize with **[ThorMCP-Hub Technical Architecture & Development Guide](https://github.com/bboti86/ThorMCP-Hub/blob/main/docs/ARCHITECTURE.md)**:

- **Payload (`SyncSnapshotPayload`):** Carries `schema_version = 1`, `device_id`, `device_name`, `app_version`, `lan_mcp_url` (`http://<lan-ip>:<port>/mcp` when `bindToLan = true`), `auth_required`, `snapshot_hash`, `synced_at`, `retroarch_base_path`, `games` (`SyncGameDto` including `device_game_id`, `rom_path`, `file_size_bytes`, and sorted `save_files`), `installed_emulators` (`SyncEmulatorDto`), and `retroarch_cores` (`SyncRetroArchCoreDto`).
- **Canonical Hash Determinism (`CanonicalHashSeed`):** `SyncSnapshotBuilder` computes a SHA-256 hex digest (`snapshot_hash`) with `encodeDefaults = true` and `explicitNulls = true` after sorting `games` by `rom_path`, `save_files` by `path`, `installed_emulators` by `package_name`, `retroarch_cores` by `(core_name, file_name)`, and `supported_platforms` lexicographically. Volatile transport/runtime fields (`synced_at`, `lan_mcp_url`, `app_version`, `auth_required`) are excluded so Wi-Fi IP changes do not invalidate identical library hashes.
- **Push Sync (`HubSyncClient`):** `testConnection()` calls `GET /api/sync/ping` with `Authorization: Bearer <hubApiToken>`. `pushSnapshot(lanIp, force)` serializes under `syncMutex`, skips unchanged pushes matching `(lastPushedHash, lastPushedUrl)` unless `force = true`, gzip-compresses JSON payloads with `Content-Encoding: gzip` to `POST /api/sync/push`, records `hub:sync_push` in `ServerRuntimeState`, and triggers automatically from `McpForegroundService` after `LibraryIndexer` finishes when `isHubSyncConfigured && autoSyncToHub`.
- **Pull Sync (`KtorMcpHost`):** Exposes `GET /api/sync/snapshot` guarded by `ThorBearerAuth`, returning strong `ETag: "<snapshot_hash>"`, `304 Not Modified` on matching `If-None-Match` (`W/`-tolerant), and gzip compression when `Accept-Encoding: gzip` is present.

### Exposed MCP Surface (`v0.2.0`)

`ThorMcpServerBuilder` advertises `ServerCapabilities.Tools(listChanged = true)` and `ServerCapabilities.Resources(subscribe = false, listChanged = true)`:

- **Core Tools (always registered):**
  - `search_local_library`: FTS4 prefix query (`query`) + normalized SQL filters (`platform`, `genre`, `has_save_data`, `sort_by` in `default | size_desc | size_asc | title | last_played`, `limit` clamped `1..100`). Falls back to `searchFiltered` when `query` produces no FTS tokens. Each summary item exposes `file_size_bytes`, `file_size_mb`, `metadata_source`, `has_cover_art`, `has_manual_pdf`, `has_save_data`, and `last_played_timestamp`.
  - `get_local_game_details`: Exact ID, exact/normalized title, or substring `LIKE` lookup returning full scraped metadata, `file_size_bytes`, `file_size_mb`, `save_files_total_bytes`, `total_disk_bytes`, `total_disk_mb`, resolved art/manual paths, deserialized save-file list, and compatible installed emulators.
  - `list_installed_emulators`: Without `platform`, returns all detected emulators, frontends (`category == "launcher"`), and RetroArch cores. When `platform` is supplied, excludes launchers and unrelated non-custom entries, returning only compatible emulators and platform-matched RetroArch cores.
  - `search_external_gamedb`: Queries IGDB v4 (`query`, `platform`, `genre`, `similar_to`, `exclude_owned`), cross-referencing local `GameDao.getAllOwnedTitles()` and optional RomM search results via `OwnershipMatcher` to tag each result as `OWNED_ON_DEVICE`, `AVAILABLE_ON_ROMM`, or `NOT_OWNED`.
- **Dynamic Tools (hot-synced via `syncDynamicTools`, always calling `server.removeTool(...)` before re-adding):**
  - `check_romm_server`: Active only when `settings.isRommConfigured` is true; queries `/api/roms` and tags `owned_on_device` via `OwnershipMatcher.matchLocalForRomm`.
  - `launch_game_on_device`: Active only when `settings.allowLaunchTool` is true (`true` by default). Dispatches through `GameLauncher`; when background-blocked without `SYSTEM_ALERT_WINDOW`, posts a high-priority tap-to-launch notification and returns structured JSON with `launched = false` and `launch_method = "notification_prompt"` without throwing.
- **Resources:**
  - `thor://library/stats` (`application/json`): Aggregate game counts, played vs. backlog totals, `total_storage_bytes`, rounded `total_storage_mb`, and per-platform breakdowns containing both `storage_bytes` and `storage_mb`.
  - `thor://emulators/installed` (`application/json`): Live `EmulatorSnapshot` including scored `retroarch_base_path`, installed apps, and detected RetroArch cores.

Every tool and resource invocation updates [`ServerRuntimeState`](../app/src/main/java/com/thormcp/app/mcp/ServerRuntimeState.kt), keeping a 50-entry rolling telemetry ring via `StateFlow`.

---

## 5. Android Background Service, Power Locks, Permissions & BAL Handling

### `McpForegroundService` Lifecycle

Implemented in [`McpForegroundService.kt`](../app/src/main/java/com/thormcp/app/service/McpForegroundService.kt) using `android:foregroundServiceType="dataSync"` (`NOTIFICATION_ID = 8765`, low-importance channel `thormcp_server_channel`):

- **Intent Actions:**
  - `ACTION_START`: Promotes to foreground (`startForegroundCompat`), builds the MCP `Server`, starts `KtorMcpHost`, acquires WakeLock/WifiLock if enabled, launches watcher coroutines, refreshes the Quick Settings tile, and runs incremental `libraryIndexer.indexLibrary(forceFull = false)`.
  - `ACTION_STOP`: Stops Ktor (`gracePeriodMillis = 500`, `timeoutMillis = 2000`), closes MCP sessions, releases locks, resets status, and stops self.
  - `ACTION_REINDEX`: Forces a full library re-index (`forceFull = true`), running transiently if the server was stopped.
  - `ACTION_RESTART`: Restarts Ktor with updated port or bind host from DataStore.
  - `onTimeout`: Gracefully stops if Android enforces a foreground service timeout.
- **Background Watchers (`SupervisorJob() + Dispatchers.IO`):**
  1. **Telemetry loop (every 3s):** Refreshes active LAN IPv4 address (`NetworkUtils`) and active MCP session count.
  2. **Periodic re-index loop (every 30m, toggleable):** Triggers incremental `LibraryIndexer` runs when `Environment.isExternalStorageManager()` is true.
  3. **Live settings observer:** Reacts to `settingsRepository.settingsFlow.distinctUntilChanged()` to toggle locks live and hot-sync dynamic MCP tools.
- **WakeLock & Wi-Fi Lock:** Non-reference-counted `PowerManager.PARTIAL_WAKE_LOCK` (`ThorMCP::ServerWakeLock`) and `WifiManager.WIFI_MODE_FULL_LOW_LATENCY` (`ThorMCP::WifiLock`).

### Android 13–15 Background Activity Launch (BAL) & Manifest Surface

Declared in [`AndroidManifest.xml`](../app/src/main/AndroidManifest.xml):

- **Permissions:** `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`, `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `SYSTEM_ALERT_WINDOW`.
- **BAL Guard & Notification Fallback:** On Android 13+ (`minSdk = 33`, `targetSdk = 35`), background services cannot silently call `startActivity` without `SYSTEM_ALERT_WINDOW` ("Display over other apps"). `MainActivity` updates `ServerRuntimeState.isAppInForeground` in `onResume()`/`onPause()`, and `AndroidLaunchPlatformBridge.canStartActivityDirectly()` permits direct `startActivity` only when `isAppInForeground() || Settings.canDrawOverlays(context)`. Otherwise, `AndroidLaunchPlatformBridge` posts a high-priority tap-to-launch `PendingIntent` notification on channel `thormcp_launch_channel` and reports `launched = false`, `launch_method = "notification_prompt"`.
- **Android 13+ Package Visibility (`<queries>`):** Explicit `<package>` entries for all 72 built-in apps plus wildcard `<intent>` queries (`ACTION_VIEW` `*/*`, `ACTION_MAIN` `CATEGORY_LAUNCHER`) for user-added custom packages.
- **System Entry Points:** [`ThorMcpTileService`](../app/src/main/java/com/thormcp/app/service/ThorMcpTileService.kt) (Quick Settings toggle), [`BootCompletedReceiver`](../app/src/main/java/com/thormcp/app/service/BootCompletedReceiver.kt) (`BOOT_COMPLETED`), static shortcuts (`res/xml/shortcuts.xml`), and `FileProvider` (`${applicationId}.fileprovider` via `res/xml/file_paths.xml`).

---

## 6. Persistence, Room FTS4 & Preferences

### Room Database (`thormcp_library.db`, Version 1)

Configured in [`ThorDatabase.kt`](../app/src/main/java/com/thormcp/app/data/db/ThorDatabase.kt) and [`GameDao.kt`](../app/src/main/java/com/thormcp/app/data/db/GameDao.kt):

- **`games` ([`GameEntity`](../app/src/main/java/com/thormcp/app/data/db/GameEntity.kt)):** Stores `id`, `title`, `normalizedTitle`, `platform`, unique `romPath`, `fileSizeBytes`, `fileModifiedAt`, scraped metadata, `coverArtPath`, `manualPdfPath`, save tracking (`hasSaveData`, `saveFilesJson`, `lastPlayedTimestamp`), `metadataSource`, and `indexedAt`.
- **`games_fts` ([`GameFtsEntity`](../app/src/main/java/com/thormcp/app/data/db/GameFtsEntity.kt)):** External-content `@Fts4(contentEntity = GameEntity::class)` virtual table over `title`, `platform`, `genre`, `description`, `developer`, and `publisher`.
- **`directory_state` ([`DirectoryStateEntity`](../app/src/main/java/com/thormcp/app/data/db/DirectoryStateEntity.kt)):** Tracks snapshot state across ROM directories, asset directories (`asset:<path>`), RetroArch playlist directories (`playlist:<path>`), and a metadata sentinel row (`__thormcp_index_meta__` storing a 64-bit FNV-1a settings fingerprint and `INDEXER_VERSION = 3`).
- **Sorting & Chunked Mutations:** `GameDao.searchFts` and `GameDao.searchFiltered` support `sortBy` (`size_desc`, `size_asc`, `title`, `last_played`, `default`) via SQLite `CASE` ordering. `applyIncrementalChanges` batches deletes (500) and upserts (250) inside `@Transaction`.
- **Safe FTS4 Queries ([`FtsQuerySanitizer`](../app/src/main/java/com/thormcp/app/data/db/FtsQuerySanitizer.kt)):** Splits on `[^\p{L}\p{N}]+`, lowercases, strips reserved FTS keywords (`AND`, `OR`, `NOT`, `NEAR`), deduplicates up to 12 prefix tokens (`"term*"`).

### Jetpack DataStore Preferences (`thormcp_settings`)

[`SettingsRepository`](../app/src/main/java/com/thormcp/app/data/prefs/SettingsRepository.kt) implements `SettingsProvider` and persists [`AppSettings`](../app/src/main/java/com/thormcp/app/data/prefs/AppSettings.kt):

- **Core Server, Paths & Integrations:** `server_port` (clamped `1024..65535`), `bind_to_lan`, `bearer_token`, multi-root `frontendAssetsPathList`, `romsRootPath`, `savesRootPath`, `customEmulatorPackageList`, IGDB/RomM credentials, and behavioral toggles (`allow_launch_tool`, `keep_wake_and_wifi_lock`, `auto_start_on_boot`, `periodic_reindex_enabled`).
- **Home Hub Sync & Device Identity:** `device_id`, `device_name`, `hub_base_url`, `hub_api_token`, and `auto_sync_to_hub`. On app startup, `SettingsRepository.ensureDeviceIdentityInitialized()` populates missing identity fields from `Build.MODEL` and a `SecureRandom` 6-hex-char suffix via `DeviceIdentityDefaults.generateDeviceId` so multi-handheld sync targets remain uniquely identifiable.

---

## 7. Multi-Frontend Library, Bundle, Disk-Size & Save Indexer

Orchestrated by [`LibraryIndexer`](../app/src/main/java/com/thormcp/app/indexer/LibraryIndexer.kt) under a `Mutex` on `Dispatchers.IO`:

1. **ROM Discovery, Strict Filtering & Bundle Collapsing (`collectRomDirectories`, max depth 6):**
   - Strictly enforces `ext in info.extensions` in [`PlatformCatalog.isSupportedRomFile`](../app/src/main/java/com/thormcp/app/indexer/PlatformCatalog.kt) whenever a platform folder hint matches (preventing `.png`/`.7z`/`.bin`/`.esp` asset leaks; bare `png` removed from `pico8`, `.esp`/`.omwaddon` removed from `openmw`, bare `bin` removed from `ps3`).
   - Ignores loose un-inferable files at the ROM root (preventing spurious `unknown` archive entries).
   - Collapses extracted multi-file bundles into single DB rows titled from manifests/headers and sized via recursive `computeDirectorySize`:
     - **Wii U (`wiiu`):** Folders with `code/*.rpx` and sibling `content/` or `meta/`; [`WiiUMetaXmlParser`](../app/src/main/java/com/thormcp/app/indexer/GameBundleParsers.kt) extracts `<longname_en>`/`<shortname_en>` and skips updates/DLC (`[Update]` / `[DLC]` / `0005000E` / `0005000C`).
     - **PS Vita (`vita`):** Folders containing `eboot.bin` or `sce_sys/`; [`ParamSfoParser`](../app/src/main/java/com/thormcp/app/indexer/GameBundleParsers.kt) parses binary `\u0000PSF` `sce_sys/param.sfo` titles.
     - **OpenMW (`openmw`):** Folders with `Data Files/` (or subfolder `.omwgame`/`.esm`); picks `.omwgame` or `Morrowind.esm` as primary path while counting all plugins/data files into disk size.
     - **PS3 (`ps3`):** Extracted `PS3_GAME/` / `PS3_DISC.SFB` / `PARAM.SFO` + `USRDIR/` folders plus standalone `.pkg` files; [`Ps3PkgParser`](../app/src/main/java/com/thormcp/app/indexer/GameBundleParsers.kt) checks plaintext embedded `\u0000PSF` headers (initial 256 KB) and falls back to the PKG Content ID at `0x30` for opaque CDN filenames.
   - **Switch Filtering ([`SwitchFileFilter`](../app/src/main/java/com/thormcp/app/indexer/GameBundleParsers.kt)):** Skips `[UPD]`/`[DLC]`/`[PATCH]` tags, non-`000` Title IDs (e.g., `...800` updates / `...001` DLCs), and non-zero multiple-of-`65536` version tags (`[v65536]`).
   - **Multi-File Disc Sizing (`computeRomSizeBytes`):** Skips duplicate raw `.bin` tracks alongside `.cue`/`.m3u` sheets for `psx`, `segacd`, `saturn`, `pcengine`, `pcenginecd`, `ps2`, while summing all referenced `.bin` / disc files referenced inside the `.cue` (`FILE "..."`) or `.m3u` into `GameEntity.fileSizeBytes`.
   - **Title Cleanup ([`RomFilenameNormalizer`](../app/src/main/java/com/thormcp/app/indexer/RomFilenameNormalizer.kt)):** Strips No-Intro/Redump `(...)`, `[...]`, `{...}` tags, underscores, and trailing `-decrypted` markers.
2. **Incremental Cache Validation:** Short-circuits only if `INDEXER_VERSION` (`3`), the settings fingerprint sentinel, all ROM dir states, all `asset:<dir>` mtimes/counts, all `playlist:<dir>` mtimes/counts, save timestamps, and all ROM + external playlist ROM file sizes/mtimes remain identical.
3. **Multi-Root Metadata & Artwork Resolution:**
   - Parses `gamelist.xml`/`*_gamelist.xml` & LaunchBox `Data/Platforms/*.xml` ([`GamelistXmlParser`](../app/src/main/java/com/thormcp/app/indexer/GamelistXmlParser.kt)), Pegasus/Daijishō `metadata*.txt` ([`PegasusMetadataParser`](../app/src/main/java/com/thormcp/app/indexer/PegasusMetadataParser.kt)), JSON manifests ([`JsonMetadataParser`](../app/src/main/java/com/thormcp/app/indexer/JsonMetadataParser.kt)), and RetroArch `.lpl` playlists ([`RetroArchPlaylistParser`](../app/src/main/java/com/thormcp/app/indexer/RetroArchPlaylistParser.kt)) scanned across `savesRoot/playlists`, `savesRoot.parent/playlists`, and `/storage/emulated/0/RetroArch/playlists`.
   - Builds a single-pass `AssetFileIndex` across `frontendAssetsPathList` prioritizing `covers`/`boxfront`/`boxart` over `3dboxes`/`miximages` over `images`/`media`/`named_boxarts` over `screenshots`, supporting both platform-first (`<platform>/covers/...`), category-first (`covers/<platform>/...`), ES-DE `downloaded_media/`, LaunchBox `Images/` & `Manuals/`, Pegasus per-game `media/`, Skraper suffixes (`-01`, `-image`, `-cover`, `-boxart`, `-thumb`), and vendor/alias folder names (`tg16`, `Nintendo - Super Nintendo Entertainment System`).
4. **Save Scanning ([`SaveStateScanner`](../app/src/main/java/com/thormcp/app/indexer/SaveStateScanner.kt)):** Traverses `savesRootPath`, `<savesRoot>/saves|states`, `<savesRoot>/../states|States`, `romsRootPath`, and default RetroArch/PPSSPP/DraStic folders.

### Platform Catalog (`PlatformCatalog`)

Defines **39 canonical platforms** (`nes`, `snes`, `gb`, `gbc`, `gba`, `nds`, `3ds`, `n64`, `gc`, `wii`, `wiiu`, `switch`, `psx`, `ps2`, `psp`, `vita`, `genesis`, `sms`, `gamegear`, `segacd`, `saturn`, `dreamcast`, `arcade`, `neogeo`, `pcengine`, `pcenginecd`, `atari2600`, `atari5200`, `atari7800`, `scummvm`, `dos`, `openmw`, `pico8`, `ps3`, `xbox`, `xbox360`, `windows`, `ports`, `flash`), vendor-prefix stripping (`nintendo `, `sony `, `sega `, `microsoft `, `atari `, `nec `, `snk ` + leading `-`), and `normalizeIgdbPlatforms()` for reverse mapping IGDB numeric IDs/names cleanly.

---

## 8. Emulator Discovery & Game Launching

### `EmulatorCatalog` & `EmulatorDetector`

- **[`EmulatorCatalog`](../app/src/main/java/com/thormcp/app/emulators/EmulatorCatalog.kt):** Maintains **72 built-in package descriptors** (**48** standalone emulators/native runners, **3** RetroArch variants including Atari 2600/5200/7800 & PC Engine CD, and **21** Android frontends with `category = "launcher"`). Exposes `inferPlatformsForKnownCore`, `inferPlatformsForCore`, `inferCoreSoFileName`, and `preferredCoreSoForPlatform` (including `Stella`, `atari800`/`a5200`, `ProSystem`, `Geargrafx`, and `Beetle PCE` mappings).
- **[`EmulatorDetector`](../app/src/main/java/com/thormcp/app/emulators/EmulatorDetector.kt):**
  - Excludes `category == "launcher"` entries and empty-platform non-custom entries whenever `platformFilter` is supplied.
  - Scores candidate RetroArch roots (`defaultRetroArchRoot`, `savesRoot.parent`, `savesRoot`) preferring directories containing `cores/` (+4), `config/` (+3), `playlists/` (+3), `retroarch.cfg` (+3), and `info/` (+2) so `retroArchBasePath` points to `/storage/emulated/0/RetroArch` even when `savesRootPath` is customized.
  - Detects RetroArch cores across `cores/*.so`, `playlists/*.lpl`, `config/<Core>/`, known core subdirectories inside save/state folders (`saves_dir`, e.g., `Geargrafx/` while ignoring generic platform folders like `snes/`), and fallback `info/*.info`.

### `GameLauncher` Intent Dispatch

[`GameLauncher`](../app/src/main/java/com/thormcp/app/emulators/GameLauncher.kt) selects explicit `emulator_package` override or highest-priority compatible emulator (`standalone` → `retroarch` → `custom`, returning `launched = false` cleanly when none exists) and executes through `LaunchPlatformBridge`:

1. **BAL Safety Check:** Calls `bridge.canStartActivityDirectly()`. If backgrounded without `SYSTEM_ALERT_WINDOW`, posts the appropriate tap-to-launch notification and returns `launched = false`, `launch_method = "notification_prompt"`.
2. **RetroArch (`ACTION_MAIN` → `RetroActivityFuture`):** Uses `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TOP`, passes `ROM`, `LIBRETRO` resolved via `resolveRetroArchCorePath` (`.so` path → detected core `fileName` under `/data/data/<pkg>/cores/` → `preferredCoreSoForPlatform`), `CONFIGFILE` resolved via `resolveRetroArchConfigPath` (`savesRoot/retroarch.cfg` → `savesRoot.parent/retroarch.cfg` → `/storage/emulated/0/RetroArch/retroarch.cfg` → `/storage/emulated/0/Android/data/<pkg>/files/retroarch.cfg`), and `QUITFOCUS`.
3. **Standalone `ACTION_VIEW`:** Generates `FileProvider` `content://` URI + MIME type, attaches `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TOP | FLAG_GRANT_READ_URI_PERMISSION` and emulator extras (`bootPath` for AetherSX2/NetherSX2/ARMSX2, `AutoStartFile` for Dolphin).
4. **Main Activity Fallback:** `getLaunchIntentForPackage` carrying `ROM` and `bootPath` extras when `ACTION_VIEW` does not resolve.

---

## 9. External Game DB, Home Server & Ownership Matching

- **[`IgdbClient`](../app/src/main/java/com/thormcp/app/external/IgdbClient.kt):** Ktor OkHttp client (`10s` connect, `15s` request & socket timeouts). Caches Twitch OAuth2 `client_credentials` tokens under `tokenMutex` (refreshing 5 minutes early / on HTTP `401`), maps `PlatformCatalog.igdbPlatformIdsFor`, resolves `similar_to` chains, and returns `platformIds` alongside display names on `IgdbGameResult`.
- **[`RommClient`](../app/src/main/java/com/thormcp/app/external/RommClient.kt):** Ktor OkHttp client (`8s` connect, `12s` request & socket timeouts) supporting `Bearer` token and HTTP Basic Auth across `/api/platforms` and `/api/roms`.
- **[`OwnershipMatcher`](../app/src/main/java/com/thormcp/app/mcp/OwnershipMatcher.kt):** Indexes local `OwnedTitleInfo` entries by both exact `normalizedTitle` and article-stripped unordered token sets (`canonicalTokenSet`, for titles with >= 2 tokens such as matching `"Super Mario World: Super Mario Advance 2"` against `"Super Mario Advance 2 - Super Mario World"`). Constrains matches by normalized platform using `PlatformCatalog.normalizeIgdbPlatforms` (tagging unmapped external platforms as `"external:<name>"` sentinels to eliminate cross-platform false positives) and `RommSearchResult` `platformSlug`/`platformName`.

---

## 10. Jetpack Compose UI Architecture

Built for crisp legibility on both the AYN Thor's **3.92" bottom OLED screen** and **16:9 top display**:

- **Theme & System Chrome ([`Theme.kt`](../app/src/main/java/com/thormcp/app/ui/theme/Theme.kt), [`MainActivity.kt`](../app/src/main/java/com/thormcp/app/ui/MainActivity.kt)):** True black `#05070B` (`ThorOledBlack`), `#0D1118` cards, cyan/emerald/amber/rose status accents, edge-to-edge dark system bars, and `onResume`/`onPause` hooks tracking `hasOverlayPermission` and `isAppInForeground`.
- **Dashboard ([`DashboardScreen.kt`](../app/src/main/java/com/thormcp/app/ui/DashboardScreen.kt)):** Storage (`MANAGE_EXTERNAL_STORAGE`) and Overlay (`ACTION_MANAGE_OVERLAY_PERMISSION`) onboarding banners, server switch with pulsing indicator and `LAUNCH READY` / `LAUNCH: NOTIFY` plus `HUB READY` / `HUB SYNCING` / `HUB SYNCED` / `HUB ERROR` status badges, one-tap LAN/local endpoint + `buildMcpClientConfigJson` copy controls, library stats card with inline **Sync Hub** trigger and last-sync message when configured, and live tool-call telemetry log.
- **Library Preview ([`LibraryScreen.kt`](../app/src/main/java/com/thormcp/app/ui/LibraryScreen.kt), [`ThorComponents.kt`](../app/src/main/java/com/thormcp/app/ui/components/ThorComponents.kt)):** FTS search + platform filter chips, cover art LRU cache (`CoverArtCache`, 64 entries with `inSampleSize` downsampling), file sizes, PDF badges, save timestamps, and interactive emulator launch dialog.
- **Settings ([`SettingsScreen.kt`](../app/src/main/java/com/thormcp/app/ui/SettingsScreen.kt)):** SAF `OpenDocumentTree` pickers, multi-frontend preset chips, 48-hex-char Bearer generator (`SecureRandom`), IGDB & RomM connection testers, **HOME HUB SYNC (MULTI-DEVICE)** card (`Device Name`, `Device ID`, `ThorMCP-Hub Base URL`, `Hub Sync / Bearer Token`, **Auto-Sync After Index**, **Test Connection**, and **Sync Now**), Overlay permission status/manage control beside `allowLaunchTool`, and expandable **Detected Emulators & Cores**.

---

## 11. Local Development & Testing

### Prerequisites & Gradle Commands

Requirements: **JDK 21** (or JDK 17+) and Android SDK (`compileSdk = 36`, `build-tools 35.0.0`).

```bash
# Run all pure-JVM unit tests (40 tests / 15 suites)
./gradlew testDebugUnitTest --no-daemon

# Build debug APK -> app/build/outputs/apk/debug/thormcp-v0.2.0-debug.apk
./gradlew assembleDebug --no-daemon

# Build unsigned or signed release APK with explicit version overrides
./gradlew assembleRelease -PversionName=0.2.0 -PversionCode=2000 --no-daemon
```

### Automated Test Suite (`40 Tests` / `15 Suites`)

Unit tests run purely on the JVM (mocking Android OS boundaries through `SettingsProvider`, `PackageInspector`, `EmulatorLookup`, and `LaunchPlatformBridge`):

| Test Suite | Coverage |
|---|---|
| `FtsQuerySanitizerTest` | Punctuation stripping, FTS4 operator removal, deduplication, lowercasing |
| `GamelistXmlParserTest` | EmulationStation XML parsing, ISO/ES dates, timestamps |
| `FrontendMetadataParsersTest` | Pegasus `metadata.pegasus.txt`, LaunchBox `Data/Platforms/*.xml`, XML entities, multi-path `AppSettings` |
| `JsonMetadataParserTest` | JSON arrays, wrappers, and path-keyed manifests |
| `RetroArchPlaylistParserTest` | Modern JSON and legacy 6-line `.lpl` playlists |
| `RomFilenameNormalizerTest` | Region/revision tag stripping, chained save suffixes, `-decrypted` removal, title matching |
| `EmulatorAndPlatformCatalogTest` | Uniqueness of 72 package IDs, strict `isSupportedRomFile`, Atari 2600/5200/7800 + `pcenginecd` aliases, `Geargrafx`/`Stella`/`a5200`/`ProSystem` cores, `formatVersionTag`, `buildMcpClientConfigJson` |
| `EmulatorDetectorTest` | Launcher exclusion under `platformFilter`, `retroArchBasePath` scoring, `Geargrafx` save-dir detection (ignoring platform folders) |
| `GameLauncherTest` | BAL `notification_prompt` safety guard, RetroArch `CONFIGFILE` 4-tier fallback precedence, detected core `fileName` selection |
| `LibraryIndexerTest` | Wii U/Vita/OpenMW/PS3 bundle collapsing, Switch update/DLC filtering, PS3 PKG SFO & Content ID extraction, loose root zip suppression, `.cue` track disk size summing, multi-root playlists, category-first/alias artwork, incremental cache invalidation |
| `ExternalClientsTest` | Mock HTTP tests for Twitch OAuth caching, APICalypse queries, RomM platform resolution |
| `HubSyncClientTest` | `DeviceIdentityDefaults`, deterministic `SyncSnapshotBuilder` SHA-256 hash stability, gzipped `POST /api/sync/push`, hash dedup skipping, `force = true` re-push, `/api/sync/ping` test |
| `KtorMcpServerTest` | In-memory `testApplication` + **real live TCP loopback `KtorMcpHost` CIO + `OkHttp` client** end-to-end handshake (`/health` identity, `401` Bearer guard, `GET /api/sync/snapshot` gzip/`ETag`/`304`, `initialize`, `tools/list`, `tools/call`, `resources/read`) |
| `OwnershipMatcherAndServerToolsTest` | Platform-aware IGDB & RomM ownership matching, reordered GBA/SNES token-set matching, `sort_by=size_desc`, per-game/save disk totals in JSON responses, `thor://library/stats` `storage_mb`, `notification_prompt` MCP tool output |
| `UiFormattersTest` | Byte size & uptime formatting helpers |

---

## 12. Release Signing, CI/CD & Obtainium Pipeline (Maintainers / Forks)

### Repository Workflows

- **[`ci.yml`](../.github/workflows/ci.yml):** Runs `./gradlew testDebugUnitTest assembleDebug --no-daemon` on every push or pull request targeting `main`.
- **[`release.yml`](../.github/workflows/release.yml):** Triggered by git tags matching `v*.*.*` or manual `workflow_dispatch` (`version_name` input):
  1. Computes deterministic monotonic `versionCode = MAJOR * 1_000_000 + MINOR * 1_000 + PATCH` (`v0.2.0` → `2000`) so Obtainium in-place upgrades never downgrade or fail version checks.
  2. Decodes `SIGNING_KEYSTORE_BASE64` into `${{ runner.temp }}/release.jks`.
  3. Enforces release signing inside `app/build.gradle.kts` (`gradle.taskGraph.whenReady` aborts any CI release build missing `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, or `KEY_PASSWORD`).
  4. Runs `./gradlew assembleRelease -PversionName=... -PversionCode=... --no-daemon` and asserts that `app/build/outputs/apk/release/` contains **exactly one** `.apk` (`thormcp-v<versionName>.apk`) so Obtainium selects the right asset unambiguously.
  5. Publishes the GitHub Release via `softprops/action-gh-release@v2` with auto-generated release notes.

### First-Time Fork / Maintainer Keystore Setup

Consistent signing is mandatory so Obtainium can update installed builds in place:

1. **Generate a release keystore once:**
   ```bash
   keytool -genkeypair -v \
     -keystore thormcp-release.jks \
     -alias thormcp \
     -keyalg RSA \
     -keysize 2048 \
     -validity 10000
   ```
2. **Base64-encode the `.jks` file without line wrapping:**
   - Linux: `base64 -w 0 thormcp-release.jks`
   - macOS: `base64 -i thormcp-release.jks | tr -d '\n'`
3. **Add the 4 GitHub Repository Secrets** (*Settings → Secrets and variables → Actions*):
   - `SIGNING_KEYSTORE_BASE64`
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS`
   - `KEY_PASSWORD`
4. **Tag and push a release:**
   ```bash
   git tag -a v0.2.0 -m "ThorMCP v0.2.0"
   git push origin v0.2.0
   ```
