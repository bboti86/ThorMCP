# ThorMCP Technical Architecture

> Detailed technical reference for **ThorMCP v0.1.2** (`com.thormcp.app`) — a native Kotlin Android Model Context Protocol (MCP) host, multi-frontend ROM/save indexer, emulator discovery engine, and IGDB/RomM bridge tailored for the **AYN Thor** dual-screen handheld.

---

## 1. System Overview

ThorMCP hosts an embedded Ktor CIO HTTP/SSE MCP server inside a sticky Android `ForegroundService` (`dataSync`), backed by a Room SQLite + FTS4 local library index, Jetpack DataStore preferences, `PackageManager` emulator/frontend discovery, and outbound Ktor OkHttp API clients for IGDB v4 and RomM.

```mermaid
flowchart TD
    Clients["MCP Clients (Antigravity, Claude Code, Cursor, On-Device)"] -->|Streamable HTTP /mcp, Legacy /sse, GET /health| KtorHost["KtorMcpHost (Ktor CIO + CORS + ThorBearerAuth)"]
    KtorHost --> McpSdk["ThorMcpServerBuilder (MCP Kotlin SDK 0.16.0)"]

    App["ThorMcpApplication (AppContainer Lazy DI)"] --> Service["McpForegroundService (WakeLock + WifiLock + Watchers)"]
    Tile["ThorMcpTileService (Quick Settings)"] --> Service
    Boot["BootCompletedReceiver (BOOT_COMPLETED)"] --> Service
    UI["Jetpack Compose UI (MainActivity + MainViewModel)"] --> Service
    UI --> App

    Service --> KtorHost
    Service --> McpSdk
    McpSdk --> State["ServerRuntimeState (StateFlows + 50-entry Tool Log)"]
    State --> UI

    McpSdk --> DB["ThorDatabase (Room + FTS4 + DirectoryState)"]
    McpSdk --> Detector["EmulatorDetector + EmulatorCatalog"]
    McpSdk --> Launcher["GameLauncher (RetroActivityFuture / ACTION_VIEW)"]
    McpSdk --> External["IgdbClient (Twitch OAuth) + RommClient"]

    Indexer["LibraryIndexer (Mutex + IO Dispatcher)"] --> Parsers["Parsers: GamelistXml, Pegasus, Json, RetroArch LPL, Normalizer"]
    Indexer --> Saves["SaveStateScanner (Saves & States)"]
    Indexer --> DB
    Service -->|Startup + 30m Periodic + Manual Trigger| Indexer
    Prefs["SettingsRepository (DataStore Preferences)"] --> Service
    Prefs --> Indexer
    Prefs --> Detector
    Prefs --> McpSdk
```

---

## 2. Build Toolchain, Targets & Dependency Stack

Defined in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml) and [`app/build.gradle.kts`](../app/build.gradle.kts):

| Component | Version / Configuration | Notes |
|---|---|---|
| **Android SDK** | `minSdk = 33`, `targetSdk = 35`, `compileSdk = 36` | Designed for Android 13+ package visibility and storage APIs |
| **Java / Kotlin Toolchain** | Kotlin `2.4.21`, KSP `2.3.15`, `JvmTarget.JVM_17` | CI builds run on Temurin JDK 21 |
| **Build System** | Gradle `8.14.4`, AGP `8.13.2` | Dynamic `-PversionName` & `-PversionCode` overrides supported |
| **UI Stack** | Jetpack Compose BOM `2026.03.00`, Material 3, Icons Extended, `core-splashscreen` `1.2.0`, `activity-compose` `1.12.4`, Lifecycle `2.10.0` | Dark-first OLED Material 3 theme; debug build adds `.debug` suffix |
| **MCP SDK** | `io.modelcontextprotocol:kotlin-sdk-server:0.16.0` | Official Kotlin MCP Server SDK |
| **HTTP Server & Client** | Ktor `3.5.2` (`ktor-server-cio`, `sse`, `cors`, `content-negotiation`, `kotlinx-json`, `ktor-client-okhttp`) | Embedded CIO engine for low memory overhead on handhelds |
| **Persistence** | Room `2.8.5` (Runtime + KTX + KSP), DataStore Preferences `1.3.0` | SQLite with FTS4 full-text search + atomic incremental upsert/delete |
| **Serialization & Async** | `kotlinx-coroutines-android` `1.11.0`, `kotlinx-serialization-json` `1.11.0`, `slf4j-simple` `2.0.17` | Lenient JSON parsing for third-party APIs and metadata files |

### Dependency Injection (`AppContainer`)

ThorMCP avoids heavy reflection-based DI frameworks in favor of a manual lazy singleton container [`AppContainer`](../app/src/main/java/com/thormcp/app/ThorMcpApplication.kt) instantiated in `ThorMcpApplication.onCreate()`. Both `MainViewModel` (via `AndroidViewModel.getApplication()`) and `McpForegroundService` share identical instances of `ThorDatabase`, `SettingsRepository`, `ServerRuntimeState`, `LibraryIndexer`, `EmulatorDetector`, `GameLauncher`, `IgdbClient`, `RommClient`, and `ThorMcpServerBuilder`.

---

## 3. Package & Component Map

| Package | Key Classes | Responsibility |
|---|---|---|
| `com.thormcp.app` | `ThorMcpApplication`, `AppContainer` | App lifecycle and manual lazy DI graph |
| `com.thormcp.app.data.db` | `ThorDatabase`, `GameEntity`, `GameFtsEntity`, `DirectoryStateEntity`, `GameDao`, `DirectoryStateDao`, `FtsQuerySanitizer` | Room SQLite schema, FTS4 full-text search, directory snapshot state |
| `com.thormcp.app.data.prefs` | `AppSettings`, `SettingsRepository` | Jetpack DataStore persistence, validation, and multi-path helpers |
| `com.thormcp.app.indexer` | `LibraryIndexer`, `PlatformCatalog`, `GamelistXmlParser`, `PegasusMetadataParser`, `JsonMetadataParser`, `RetroArchPlaylistParser`, `RomFilenameNormalizer`, `SaveStateScanner` | Multi-frontend metadata ingestion, ROM discovery, asset matching, save detection |
| `com.thormcp.app.emulators` | `EmulatorCatalog`, `EmulatorDetector`, `GameLauncher` | 72 built-in packages (emulators/runners/frontends), RetroArch core discovery, intent launch |
| `com.thormcp.app.external` | `IgdbClient`, `RommClient` | Twitch OAuth2 token caching, IGDB APICalypse queries, RomM REST client |
| `com.thormcp.app.mcp` | `KtorMcpHost`, `ThorMcpServerBuilder`, `ServerRuntimeState` | Ktor CIO embedding, auth/CORS plugins, 6 MCP tools, 2 MCP resources, telemetry |
| `com.thormcp.app.service` | `McpForegroundService`, `ThorMcpTileService`, `BootCompletedReceiver`, `NetworkUtils` | Persistent background lifecycle, WakeLock/WifiLock, Quick Settings Tile, boot trigger |
| `com.thormcp.app.ui` | `MainActivity`, `MainViewModel`, `DashboardScreen`, `LibraryScreen`, `SettingsScreen`, `ThorComponents`, `Theme` | 3-tab OLED Compose UI, cover art LRU cache, client JSON config generator |

---

## 4. MCP Server & Transport Architecture

Implemented in [`KtorMcpHost.kt`](../app/src/main/java/com/thormcp/app/mcp/KtorMcpHost.kt) and [`ThorMcpServerBuilder.kt`](../app/src/main/java/com/thormcp/app/mcp/ThorMcpServerBuilder.kt).

### Embedded HTTP / SSE Hosting

`KtorMcpHost` runs an embedded Ktor `CIO` engine bound to either `0.0.0.0` (`bindToLan = true`) or `127.0.0.1` (`bindToLan = false`), defaulting to port `8765`:

- **Streamable HTTP (`POST` / `GET` / `DELETE /mcp`):** Wired via `mcpStreamableHttp(...)` with `sseHeartbeatConfig { period = 15.seconds }`, `sessionIdleTimeout = 30.minutes`, `maxSessions = 64`, and `enableDnsRebindingProtection = !bindToLan` so LAN connections from remote machines are permitted when LAN mode is enabled. Note: `mcpStreamableHttp` installs Ktor `ContentNegotiation` and `SSE` automatically, so manual installation of `ContentNegotiation` is intentionally omitted to prevent duplicate plugin conflicts.
- **Legacy HTTP + SSE (`/sse`):** Wired via `route("/sse") { mcp(...) }` for older mobile or desktop clients that only support legacy SSE.
- **Health Endpoint (`GET /health`):** Unauthenticated JSON summary reporting `status`, `server`, `version`, `indexed_games`, `active_sessions`, and `auth_required`.

### Authentication & CORS

- **Bearer Token Middleware (`ThorBearerAuth` plugin):** Intercepts requests targeting `/mcp`, `/mcp/*`, `/sse`, or `/sse/*` (bypassing `HTTP OPTIONS` preflight requests and `/health`). When a non-blank `bearerToken` is configured, compares the `Authorization: Bearer <token>` header against the live token using constant-time `MessageDigest.isEqual` over UTF-8 bytes; rejects invalid requests with `401 Unauthorized` and `WWW-Authenticate: Bearer realm="ThorMCP"`.
- **CORS (`CORS` plugin):** Allows `OPTIONS`, `GET`, `POST`, `DELETE`, `anyHost()`, non-simple content types, and explicitly permits/exposes `Authorization`, `Mcp-Session-Id`, and `Mcp-Protocol-Version`.

### Exposed MCP Surface

`ThorMcpServerBuilder` advertises `ServerCapabilities.Tools(listChanged = true)` and `ServerCapabilities.Resources(subscribe = false, listChanged = true)`:

- **Core Tools (always registered):**
  - `search_local_library`: FTS4 prefix query (`query`) + normalized SQL filters (`platform`, `genre`, `has_save_data`, `limit` clamped `1..100`). Falls back to `searchFiltered` when `query` produces no usable FTS tokens.
  - `get_local_game_details`: Exact ID, exact/normalized title, or substring `LIKE` lookup returning full scraped metadata, resolved art/manual paths + existence flags, deserialized save-file list, and compatible installed emulators.
  - `list_installed_emulators`: Returns installed standalone emulators, frontends, and detected RetroArch cores optionally filtered by normalized `platform`.
  - `search_external_gamedb`: Queries IGDB v4 (supporting `query`, `platform`, `genre`, `similar_to`, `exclude_owned`), cross-referencing local `GameDao.getAllOwnedTitles()` and optional RomM search results to tag every game with `OWNED_ON_DEVICE`, `AVAILABLE_ON_ROMM`, or `NOT_OWNED`.
- **Dynamic Tools (hot-synced via `syncDynamicTools`, always calling `server.removeTool(...)` before re-adding):**
  - `check_romm_server`: Registered only when `settings.isRommConfigured` is true; queries `/api/roms` and tags hits with `OWNED_ON_DEVICE`.
  - `launch_game_on_device`: Registered only when `settings.allowLaunchTool` is true (`true` by default); fires an Android emulator launch intent for `game_id` (with optional `emulator_package` override).
- **Resources:**
  - `thor://library/stats` (`application/json`): Aggregate counts, total storage bytes, and per-platform game/played/bytes breakdown.
  - `thor://emulators/installed` (`application/json`): Live `EmulatorSnapshot` serialized to JSON.

Every tool and resource invocation passes through `executeLoggedTool` / `executeLoggedResource`, recording timestamp, truncated argument/result summaries, execution duration (`ms`), and success status into [`ServerRuntimeState`](../app/src/main/java/com/thormcp/app/mcp/ServerRuntimeState.kt) (which retains a rolling ring of the latest 50 calls via `StateFlow`).

---

## 5. Android Background Service, Power Locks & Permissions

### `McpForegroundService` Lifecycle

Implemented in [`McpForegroundService.kt`](../app/src/main/java/com/thormcp/app/service/McpForegroundService.kt) using `android:foregroundServiceType="dataSync"` (`NOTIFICATION_ID = 8765`, low-importance channel `thormcp_server_channel`):

- **Supported Intent Actions:**
  - `ACTION_START`: Starts foreground notification immediately (`startForegroundCompat`), builds the MCP `Server`, launches `KtorMcpHost`, acquires power/Wi-Fi locks if enabled, starts watcher coroutines, refreshes the Quick Settings tile, and runs an incremental `libraryIndexer.indexLibrary(forceFull = false)` if storage permission is granted.
  - `ACTION_STOP`: Stops Ktor cleanly (`gracePeriodMillis = 500`, `timeoutMillis = 2000`), closes MCP server sessions, releases locks, clears runtime running state, and calls `stopForeground(STOP_FOREGROUND_REMOVE)` + `stopSelf()`.
  - `ACTION_REINDEX`: Forces a full library re-index (`forceFull = true`). If the server wasn't already running, runs headless as a short-lived foreground task and stops itself once finished.
  - `ACTION_RESTART`: Tears down Ktor and restarts it with updated DataStore settings (triggered after port or bind address changes).
  - `onTimeout`: Gracefully shuts down the service if the OS enforces a foreground service timeout.
- **Background Watchers (`SupervisorJob() + Dispatchers.IO`):**
  1. **Telemetry loop (every 3s):** Refreshes active `NetworkUtils.getLocalWifiIpv4Address` IPv4 address and `ktorHost.activeSessionCount()`.
  2. **Periodic re-index loop (every 30m, toggleable):** Performs incremental storage scans when `Environment.isExternalStorageManager()` is true.
  3. **Live settings observer:** Collects `settingsRepository.settingsFlow.distinctUntilChanged()` to acquire/release WakeLock/WifiLock live and call `syncDynamicTools` whenever `allowLaunchTool` or RomM credentials change.
- **WakeLock & Wi-Fi Lock:** Non-reference-counted `PowerManager.PARTIAL_WAKE_LOCK` (`ThorMCP::ServerWakeLock`) and `WifiManager.WIFI_MODE_FULL_LOW_LATENCY` (`ThorMCP::WifiLock`) prevent Android from dropping persistent SSE/HTTP streams when the AYN Thor's top or bottom OLED screen sleeps.

### Manifest Permissions, Visibility & Entry Points

Declared in [`AndroidManifest.xml`](../app/src/main/AndroidManifest.xml):

- **Permissions:** `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `MANAGE_EXTERNAL_STORAGE` (for arbitrary `/storage/emulated/0/...` & microSD ROM/save/frontend traversal), `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`, `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`.
- **Android 13+ Package Visibility (`<queries>`):** Explicitly declares all 72 known `<package>` IDs plus wildcard `<intent>` queries (`ACTION_VIEW` `*/*` and `ACTION_MAIN` `CATEGORY_LAUNCHER`) so custom user-entered packages in Settings are also queryable via `PackageManager`.
- **System Integrations:**
  - [`ThorMcpTileService`](../app/src/main/java/com/thormcp/app/service/ThorMcpTileService.kt): Quick Settings tile showing `:8765` / `Stopped` and toggling the server on click.
  - [`BootCompletedReceiver`](../app/src/main/java/com/thormcp/app/service/BootCompletedReceiver.kt): Async `BroadcastReceiver` (`goAsync()`) starting the service on `BOOT_COMPLETED` when `autoStartOnBoot` is enabled.
  - **Static Shortcuts (`res/xml/shortcuts.xml`):** Long-press launcher shortcuts forwarding `extra_shortcut_action` (`start`, `stop`, `reindex`) into `MainActivity`.
  - **`FileProvider` (`${applicationId}.fileprovider`):** Exposes external/cache/files storage paths (`res/xml/file_paths.xml`) as `content://` URIs when launching standalone emulators via `ACTION_VIEW`.

---

## 6. Persistence, Room FTS4 & Preferences

### Room Database (`thormcp_library.db`, Version 1)

Configured in [`ThorDatabase.kt`](../app/src/main/java/com/thormcp/app/data/db/ThorDatabase.kt):

- **`games` ([`GameEntity`](../app/src/main/java/com/thormcp/app/data/db/GameEntity.kt)):** Stores `id`, `title`, `normalizedTitle`, `platform`, unique `romPath`, `fileSizeBytes`, `fileModifiedAt`, scraped metadata (`description`, `genre`, `releaseDate`, `developer`, `publisher`, `players`, `rating`), resolved asset paths (`coverArtPath`, `manualPdfPath`), save tracking (`hasSaveData`, serialized JSON array `saveFilesJson`, `lastPlayedTimestamp`), `metadataSource`, and `indexedAt`. Indexed on `romPath` (unique), `platform`, and `normalizedTitle`.
- **`games_fts` ([`GameFtsEntity`](../app/src/main/java/com/thormcp/app/data/db/GameFtsEntity.kt)):** External-content `@Fts4(contentEntity = GameEntity::class)` virtual table indexing `title`, `platform`, `genre`, `description`, `developer`, and `publisher` synced automatically by Room triggers on `games`.
- **`directory_state` ([`DirectoryStateEntity`](../app/src/main/java/com/thormcp/app/data/db/DirectoryStateEntity.kt)):** Records `dirPath`, `lastModifiedAt`, `fileCount`, and `lastScannedAt` per scanned directory for sub-second incremental short-circuiting.
- **Batched Writes:** `GameDao.applyIncrementalChanges` runs in `@Transaction`, chunking deletes by 500 paths and upserts by 250 entities to stay safely below SQLite's bind-parameter limit.

### Safe FTS4 Query Building

[`FtsQuerySanitizer.toPrefixMatchQuery`](../app/src/main/java/com/thormcp/app/data/db/FtsQuerySanitizer.kt) prevents SQLite FTS syntax exceptions on arbitrary LLM or user input:

1. Splits input on non-alphanumeric Unicode runs (`Regex("[^\\p{L}\\p{N}]+")`).
2. Lowercases tokens and strips reserved FTS4 boolean operators (`AND`, `OR`, `NOT`, `NEAR`).
3. Deduplicates tokens, caps at 12 terms, and formats as prefix matches (`"term1* term2*"`).

### Jetpack DataStore Preferences (`thormcp_settings`)

[`SettingsRepository`](../app/src/main/java/com/thormcp/app/data/prefs/SettingsRepository.kt) stores [`AppSettings`](../app/src/main/java/com/thormcp/app/data/prefs/AppSettings.kt):

- Network config (`server_port` clamped `1024..65535`, `bind_to_lan` default `true`, `bearer_token`).
- Multi-frontend & storage paths (`retrohrai_assets_path` parsed via `frontendAssetsPathList` on `,`, `;`, `\n`; `roms_root_path`; `saves_root_path`; `custom_emulator_packages` parsed via `customEmulatorPackageList`).
- Credentials (`igdb_client_id`, `igdb_client_secret`, `romm_base_url` trimmed of trailing `/`, `romm_username`, `romm_password`, `romm_api_token`).
- Behavior toggles (`allow_launch_tool`, `keep_wake_and_wifi_lock`, `auto_start_on_boot`, `periodic_reindex_enabled`).

---

## 7. Multi-Frontend Library, Metadata & Save Indexer

Orchestrated by [`LibraryIndexer`](../app/src/main/java/com/thormcp/app/indexer/LibraryIndexer.kt) under a `Mutex` on `Dispatchers.IO`:

### Indexing Pipeline & Incremental Short-Circuit

1. **ROM Discovery (`collectRomDirectories`, max depth 6):** Walks `romsRootPath`, skipping dot-folders and support/media directories (`media`, `images`, `covers`, `boxart`, `screenshots`, `videos`, `manuals`, `gamelists`, `saves`, `states`, `bios`, `system`, `themes`, `shaders`, `cheats`). When a folder contains a `.cue` or `.m3u` descriptor for disc systems (`psx`, `segacd`, `saturn`, `pcengine`, `ps2`), raw `.bin` track files are skipped to avoid duplicate game entries.
2. **Save Scanning ([`SaveStateScanner`](../app/src/main/java/com/thormcp/app/indexer/SaveStateScanner.kt)):** Walks configured save/ROM roots plus standard RetroArch, PPSSPP (`PSP/SAVEDATA`, `PSP/PPSSPP_STATE`), and DraStic (`DraStic/backup`, `DraStic/savestates`) directories up to depth 5 (cycle-safe via `canonicalPath`). Classifies save files (`.srm`, `.sav`, `.mcd`, `.ps2`, `.dsv`, `.eep`, `.fla`, `.sra`, `.mpk`, `.raw`, `.gci`, `.rtc`) and state files (`.state*`, `.auto`, `.ppst`, `.sta`, `.slot*`, plus `.bak`/`.png` state previews) keyed via `RomFilenameNormalizer.normalizeSaveKey`.
3. **Incremental Fast Path:** When `forceFull == false`, existing games exist, every directory's `lastModifiedAt` and `fileCount` match `directory_state`, no save file is newer than the oldest `lastScannedAt`, and every ROM's `fileModifiedAt` & `fileSizeBytes` are unchanged, `LibraryIndexer` returns immediately without rewriting SQLite.
4. **Metadata Ingestion (max depth 4 across all `frontendAssetsPathList` roots + `romsRootPath`):**
   - **EmulationStation / ES-DE / RetroHrai (`gamelist.xml`, `*_gamelist.xml`)** & **LaunchBox (`Data/Platforms/*.xml`)** via [`GamelistXmlParser`](../app/src/main/java/com/thormcp/app/indexer/GamelistXmlParser.kt) (using `XmlPullParser` + `StringBuilder` text accumulation to preserve XML entities cleanly, normalizing Windows `\` separators, supporting `<Notes>`, `<ApplicationPath>`, `<MaxPlayers>`, `<CommunityStarRating>`, ES `yyyyMMdd'T'HHmmss`, and ISO-8601 dates).
   - **Pegasus / Daijishō exports (`metadata.pegasus.txt`, `metadata.txt`)** via [`PegasusMetadataParser`](../app/src/main/java/com/thormcp/app/indexer/PegasusMetadataParser.kt) (handling `collection:` platform inference, multi-line `.` descriptions, `%`/fractional ratings, `files:` blocks, and prioritized `assets.*`).
   - **JSON Metadata Manifests (`.json`, excluding `.lpl`)** via [`JsonMetadataParser`](../app/src/main/java/com/thormcp/app/indexer/JsonMetadataParser.kt) (arrays, `games`/`items`/`roms`/`entries` containers, single objects, or path-keyed maps).
   - **RetroArch Playlists (`<savesRoot>/playlists/*.lpl`)** via [`RetroArchPlaylistParser`](../app/src/main/java/com/thormcp/app/indexer/RetroArchPlaylistParser.kt) (both modern JSON `.lpl` and legacy 6-line `.lpl` format; also pulls in valid ROM paths outside `romsRootPath`).
5. **Match & Asset Resolution Priority:** Matches ROMs to scraped metadata by exact path → `(filename, platform)` → `(stem, platform)` → `(normalizedTitle, platform)` → relative path → filename fallback. Artwork and PDF manuals are then resolved in priority order:
   1. Explicit scraped path (absolute, relative to ROM dir, or relative to any frontend asset root).
   2. **ES-DE:** `<assetRoot>/downloaded_media/<platform>/{covers,3dboxes,miximages,boxfront,screenshots,titlescreens,manuals}/`.
   3. **LaunchBox:** `<assetRoot>/{Images,Manuals}/<matchedPlatformFolder>/{Box - Front,Box - 3D,Clear Logo,Screenshot - Gameplay}/` (including 1-level region subfolders and `-01` suffixes).
   4. **Pegasus:** `<romDir>/media/<gameName>/{boxFront,cover,poster,screenshot,tile,manual}.*` (case-insensitive).
   5. **RetroHrai / Sibling Folders:** `<assetRoot>/<platform>/{covers,boxart,images,media,manuals,docs}/` and `<romDir>/...`.

### Platform Normalization (`PlatformCatalog`)

[`PlatformCatalog`](../app/src/main/java/com/thormcp/app/indexer/PlatformCatalog.kt) defines **35 canonical platforms** (`nes`, `snes`, `gb`, `gbc`, `gba`, `nds`, `3ds`, `n64`, `gc`, `wii`, `wiiu`, `switch`, `psx`, `ps2`, `ps3`, `psp`, `vita`, `genesis`, `sms`, `gamegear`, `segacd`, `saturn`, `dreamcast`, `arcade`, `neogeo`, `pcengine`, `scummvm`, `dos`, `openmw`, `pico8`, `xbox`, `xbox360`, `windows`, `ports`, `flash`), mapping folder aliases, ROM extensions (including compound extensions like `.nkit.iso`, `.nkit.gcz`, `.p8.png`), IGDB platform IDs, and stripping vendor prefixes (`nintendo `, `sony `, `sega `, `microsoft `, `nec `, `snk `) cleanly for LaunchBox/frontend names.

---

## 8. Emulator Discovery & Game Launching

### `EmulatorCatalog` & `EmulatorDetector`

- [`EmulatorCatalog`](../app/src/main/java/com/thormcp/app/emulators/EmulatorCatalog.kt) maintains **72 built-in package descriptors**: **48** standalone emulators/native runners (including `Peanuts Native`, `GameNative`, `ARMSX1/2/3`, `aPS3e`, `RPCSX`, `Azahar`, `WatermelonDS`, `Eden`/`Eden Duo`, `OpenMW-DS`, `HakuX`, `Xemu Android`, `Xendroid`, `PICO-8`, `Starboard`, `Swiff`, etc.), **3** RetroArch packages, and **21** Android frontends (`category = "launcher"`, such as RetroHrai!, ES-DE, Daijishō, Beacon, LaunchBox, Pegasus, RESET Collection, ARC Browser, Argosy Launcher, DroidDeck, Cocoon FE, iiSU, etc.).
- [`EmulatorDetector`](../app/src/main/java/com/thormcp/app/emulators/EmulatorDetector.kt) queries `PackageManager.getPackageInfo` across all known + user-configured custom packages (labeling unknown custom entries from `PackageManager.getApplicationLabel`) and inspects RetroArch core availability across 4 fallback layers:
  1. `<RetroArch>/cores/*_libretro_android.so`
  2. Core references in `<RetroArch>/playlists/*.lpl`
  3. Per-core directories in `<RetroArch>/config/<Core>/`
  4. Fallback up to 60 `<RetroArch>/info/*.info` descriptors

### `GameLauncher` Intent Dispatch

[`GameLauncher`](../app/src/main/java/com/thormcp/app/emulators/GameLauncher.kt) verifies the ROM exists on disk, selects either the user-specified `emulator_package` override or the highest-priority compatible package (`standalone` before `retroarch` before `custom`), and attempts up to three launch paths:

1. **RetroArch (`ACTION_MAIN` → `RetroActivityFuture`):** Sends `ROM`, resolved `.so` `LIBRETRO` path (or `/data/data/<pkg>/cores/<preferredCore>`), optional `CONFIGFILE`, and `QUITFOCUS`.
2. **Standalone `ACTION_VIEW`:** Generates a `FileProvider` `content://` URI (falling back to `Uri.fromFile`), resolves MIME type, sets `FLAG_ACTIVITY_NEW_TASK | FLAG_GRANT_READ_URI_PERMISSION`, and attaches emulator-specific extras (`bootPath` for AetherSX2/NetherSX2/ARMSX2; `AutoStartFile` for Dolphin) if `resolveActivity` matches.
3. **Launcher Fallback (`getLaunchIntentForPackage`):** Opens the emulator main activity carrying `ROM` and `bootPath` extras when `ACTION_VIEW` is unsupported by the target app.

---

## 9. External Game DB & Home Server Clients

- **[`IgdbClient`](../app/src/main/java/com/thormcp/app/external/IgdbClient.kt):** Uses Ktor OkHttp with 15s connect / 25s request timeouts. Acquires Twitch OAuth2 `client_credentials` tokens (`https://id.twitch.tv/oauth2/token`) under a `tokenMutex`, caching until `expiresAt - 5 minutes` and retrying once on HTTP `401`. Executes APICalypse `POST https://api.igdb.com/v4/games` queries (supporting `similar_to` by first resolving `similar_games` IDs, mapping `PlatformCatalog.igdbPlatformIdsFor`, and scaling `t_cover_big` URLs).
- **[`RommClient`](../app/src/main/java/com/thormcp/app/external/RommClient.kt):** Connects to self-hosted RomM (`<baseUrl>/api/platforms` and `<baseUrl>/api/roms`) using either `Authorization: Bearer <token>` or HTTP Basic Auth, matching platform filter strings dynamically against RomM platform `slug`, `fs_slug`, and `name`, and decoding both paged object payloads (`items`/`results`) and raw JSON arrays.

---

## 10. Jetpack Compose UI Architecture

Built for crisp legibility on both the AYN Thor's **3.92" bottom OLED screen** and **16:9 top display**:

- **Theme & System Chrome ([`Theme.kt`](../app/src/main/java/com/thormcp/app/ui/theme/Theme.kt), [`MainActivity.kt`](../app/src/main/java/com/thormcp/app/ui/MainActivity.kt)):** True black `#05070B` background (`ThorOledBlack`), `#0D1118` cards, cyan `#38BDF8` / emerald `#22C55E` / amber `#F59E0B` / rose `#F43F5E` accents, Android 12+ Splash Screen, and explicit `SystemBarStyle.dark` edge-to-edge padding (`statusBarsPadding()` + `navigationBarsPadding()`).
- **Dashboard ([`DashboardScreen.kt`](../app/src/main/java/com/thormcp/app/ui/DashboardScreen.kt)):** Storage permission deep-link banner (`ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`), live server switch with pulsing dot & session/uptime counters, Local + LAN endpoint rows with one-tap copy, pretty-printed `buildMcpClientConfigJson` generator (`kotlinx.serialization.json`), library/platform stats card, and live rolling tool-call telemetry log.
- **Library Preview ([`LibraryScreen.kt`](../app/src/main/java/com/thormcp/app/ui/LibraryScreen.kt), [`ThorComponents.kt`](../app/src/main/java/com/thormcp/app/ui/components/ThorComponents.kt)):** FTS/filtered search with platform filter chips, cover thumbnails decoded off-thread with `inSampleSize` downsampling into a 64-entry `CoverArtCache` (`LruCache`), PDF manual badges, and save timestamps.
- **Settings ([`SettingsScreen.kt`](../app/src/main/java/com/thormcp/app/ui/SettingsScreen.kt)):** SAF directory pickers (`OpenDocumentTree` resolved to real filesystem paths), multi-frontend preset chips, 48-hex-char Bearer token generator (`SecureRandom`), IGDB & RomM credential inputs with live connection tests, and expandable **Detected Emulators & Cores** card (`Show all` toggle + `formatVersionTag` avoiding duplicate `v` prefixes).

---

## 11. Testing, CI/CD & Obtainium Release Pipeline

### Automated Test Suite (`22 Tests` / `10 Suites`)

| Test Suite | Coverage |
|---|---|
| `FtsQuerySanitizerTest` | Punctuation stripping, FTS4 operator removal, deduplication, lowercasing |
| `GamelistXmlParserTest` | EmulationStation XML parsing, ISO/ES dates, timestamps |
| `FrontendMetadataParsersTest` | Pegasus `metadata.pegasus.txt`, LaunchBox `Data/Platforms/*.xml`, XML entities, multi-path `AppSettings` |
| `JsonMetadataParserTest` | JSON arrays, wrappers, and path-keyed manifests |
| `RetroArchPlaylistParserTest` | Modern JSON and legacy 6-line `.lpl` playlists |
| `RomFilenameNormalizerTest` | Region/revision tag stripping, chained save suffixes, title matching |
| `EmulatorAndPlatformCatalogTest` | Uniqueness of 72 package IDs, Peanuts Native + 18 frontend IDs, vendor prefixes, `formatVersionTag`, `buildMcpClientConfigJson` |
| `ExternalClientsTest` | Mock HTTP tests for Twitch OAuth caching, APICalypse queries, RomM platform resolution |
| `KtorMcpServerTest` | In-memory `testApplication` + **real live TCP loopback `KtorMcpHost` CIO + `OkHttp` client** end-to-end handshake (`/health`, `401` Bearer guard, `initialize`, `tools/list`, `tools/call`, `resources/read`) |
| `UiFormattersTest` | Byte size & uptime formatting helpers |

### GitHub Actions & Obtainium Signing

- **[`ci.yml`](../.github/workflows/ci.yml):** Runs `./gradlew testDebugUnitTest assembleDebug --no-daemon` on every push/PR to `main`.
- **[`release.yml`](../.github/workflows/release.yml):** Triggers on `v*.*.*` tags or `workflow_dispatch`:
  1. Computes deterministic `versionCode = MAJOR * 1_000_000 + MINOR * 1_000 + PATCH` (`v0.1.2` → `1002`) so Obtainium in-place upgrades are strictly monotonic.
  2. Decodes `SIGNING_KEYSTORE_BASE64` and enforces release signing in CI (`gradle.taskGraph.whenReady` aborts any CI release build lacking all 4 signing env vars).
  3. Outputs exactly one signed APK artifact named `thormcp-v<versionName>.apk` and publishes it to GitHub Releases via `softprops/action-gh-release@v2`.
