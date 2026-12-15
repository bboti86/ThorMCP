<div align="center">
  <img src="docs/thormcp-icon.png" width="112" alt="ThorMCP Icon" />
  <h1>ThorMCP</h1>
  <p><strong>Native Android Retro Gaming Library &amp; Emulator MCP Server for the AYN Thor</strong></p>
  <p>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-38BDF8.svg" alt="MIT License" /></a>
    <img src="https://img.shields.io/badge/Android-13%2B%20(API%2033--36)-22C55E.svg" alt="Android 13+" />
    <img src="https://img.shields.io/badge/Kotlin-2.4.21-7F52FF.svg" alt="Kotlin 2.4.21" />
    <img src="https://img.shields.io/badge/MCP%20SDK-0.16.0-F59E0B.svg" alt="MCP SDK 0.16.0" />
    <a href="https://github.com/bboti86/ThorMCP/releases"><img src="https://img.shields.io/badge/Obtainium-Ready-0EA5E9.svg" alt="Obtainium Ready" /></a>
  </p>
</div>

**ThorMCP** is a lightweight, native Kotlin Android application (`minSdk = 33`, `targetSdk = 35`) designed for the **AYN Thor** dual-screen handheld. It runs a persistent local **Model Context Protocol (MCP)** server over **Streamable HTTP** (`/mcp`) and legacy **SSE** (`/sse`) using Ktor CIO and the official `io.modelcontextprotocol:kotlin-sdk`, giving desktop, mobile, and CLI AI assistants real-time visibility into your retro library, saves, emulators, IGDB, and self-hosted RomM server.

---

## Features

- **OLED-First Dual-Screen Compose UI**: Compact pure-black Material 3 interface comfortable on the AYN Thor's 3.92" bottom OLED screen as well as standard 16:9 displays, with cover-art thumbnails, Android 12+ Splash Screen, Quick Settings Tile, and static launcher shortcuts (**Start Server**, **Re-index**, **Stop Server**).
- **Persistent Background MCP Server (`ForegroundService`)**: Runs Ktor CIO with WakeLock + Wi-Fi Lock support, persistent notification actions (**Stop Server**, **Re-index Library**), optional `BOOT_COMPLETED` auto-start, live request logging, and optional constant-time Bearer token auth.
- **Multi-Frontend & ROM Library Indexer**:
  - Recursively scans user-configured ROMs, frontend metadata/asset folders (**RetroHrai!**, **ES-DE**, **Pegasus**, **LaunchBox**, **Daijishō**, **Beacon**, **RESET Collection** — comma-separated for multiple), and RetroArch/save directories.
  - Parses EmulationStation/RetroHrai `gamelist.xml`, **Pegasus** `metadata.pegasus.txt`/`metadata.txt`, **LaunchBox** `Data/Platforms/*.xml`, JSON metadata manifests, `.lpl` RetroArch playlists, plus ES-DE `downloaded_media/` and LaunchBox `Images/`/`Manuals/`, falling back cleanly to No-Intro/Redump filename normalization.
  - Cross-references `.srm`, `.sav`, `.state*`, `.mcd`, `.ps2`, `.ppst`, and emulator save directories for `hasSaveData` and `lastPlayedTimestamp`.
  - Room SQLite + **FTS4** full-text search with sub-second incremental directory/file mtime checks.
- **Emulator, Native Runner & Frontend Discovery + Direct Launch**: Detects installed standalone emulators, native runners, and frontends (**Peanuts Native**, RetroHrai!, **ES-DE**, **Daijishō**, **Beacon**, **LaunchBox**, **Pegasus**, **RESET Collection**, **ARC Browser**, Argosy Launcher, DroidDeck, Cocoon FE, iiSU, Console Launcher, RetroArch 32/64-bit, PPSSPP, AetherSX2/NetherSX2/Turnip/ARMSX2, aPS3e/ARMSX3/RPCSX, Azahar/Lime3DS/Citra, DraStic/melonDS/WatermelonDS, DuckStation/ARMSX1, M64Plus FZ/Pro, Dolphin, Cemu, Vita3K, OpenMW/OpenMW-DS, ScummVM, Flycast/Redream, Eden/Eden Duo/Sudachi/Citron/Yuzu, HakuX/Xemu, Xendroid, PICO-8, GameNative, Starboard, Swiff) plus custom package names and RetroArch cores/playlists.
- **External Game DB & Home Server**:
  - **IGDB API v4** via automatic Twitch OAuth `client_credentials` token caching/refresh, tagging every hit as `OWNED_ON_DEVICE`, `AVAILABLE_ON_ROMM`, or `NOT_OWNED`.
  - **RomM** self-hosted REST API (`/api/roms` & `/api/platforms`) with HTTP Basic Auth or OAuth2 Bearer token.

---

## Making ThorMCP Work on Your Device (AYN Thor / Android 13+)

### Step 1: Install via Obtainium (Recommended) or GitHub Releases

Every release publishes a single consistently signed APK (`thormcp-v<version>.apk`) so **Obtainium** can install and auto-update cleanly without signature mismatches.

- **Option A — Obtainium (Auto-Updates):**
  1. Open **Obtainium** on your AYN Thor.
  2. Tap **Add App**.
  3. Paste the repository URL:
     ```text
     https://github.com/bboti86/ThorMCP
     ```
  4. Obtainium automatically detects GitHub Releases and picks `thormcp-v*.apk`.
  5. Tap **Add** → **Install**.

- **Option B — Direct APK Download:**
  1. Open [GitHub Releases](https://github.com/bboti86/ThorMCP/releases) on your handheld.
  2. Download the latest `thormcp-v*.apk` asset and install it.

### Step 2: First-Run Device Permissions & Background Stability

1. **Grant All Files Access (`MANAGE_EXTERNAL_STORAGE`):**
   - Open ThorMCP. On the **Dashboard** tab, tap **Grant Storage Permission** on the amber banner, enable **Allow access to manage all files** for ThorMCP, and navigate back.
2. **Allow Notifications:**
   - When toggling the server **ON** for the first time, allow notification permission so Android displays the persistent server status bar notification with **Stop Server** and **Re-index Library** controls.
3. **Disable Battery Optimization (Recommended for Handhelds):**
   - Go to **Android Settings → Apps → ThorMCP → App battery usage → Unrestricted**.
   - Keep **Acquire WakeLock & Wi-Fi Lock** enabled in ThorMCP **Settings** so connections stay alive when either screen dims.
4. **Add the Quick Settings Tile (Optional):**
   - Swipe down your Android notification shade twice, tap the **Edit (pencil)** icon, and drag the **ThorMCP** tile into your active tiles to start/stop the MCP server from anywhere.
   - You can also long-press the ThorMCP app icon on your home screen for **Start Server**, **Re-index**, and **Stop Server** shortcuts.

### Step 3: Configure Folders & Index Your Library

1. Open the **Settings** tab in ThorMCP.
2. Set your directories using the folder picker button, one-tap frontend preset chips, or by typing paths directly:
   - **Frontend Assets / Metadata Folder(s)** (default: `/storage/emulated/0/RetroHrai`) — supports **RetroHrai!**, **ES-DE** (`/storage/emulated/0/ES-DE`), **LaunchBox** (`/storage/emulated/0/LaunchBox`), **Pegasus** (`/storage/emulated/0/Pegasus`), **Daijishō**, etc. Comma-separate multiple folders if needed.
   - **ROMs Root Folder** (default: `/storage/emulated/0/ROMs`) — organized by platform subfolder (`snes/`, `gba/`, `ps2/`, `ps3/`, `psp/`, `nds/`, `3ds/`, `gc/`, `switch/`, `xbox/`, `xbox360/`, `windows/`, `ports/`, `flash/`, etc.).
   - **RetroArch / Saves Root Folder** (default: `/storage/emulated/0/RetroArch`) — used for `.lpl` playlists, cores/info/config detection, and `.srm`/`.state` save files.
   - **Custom Emulator Packages** *(optional)* — comma-separated Android package IDs for niche or nightly emulators not in the built-in catalog.
3. Return to the **Dashboard** tab and tap **Re-index**.
4. Open the **Library** tab to verify your games, cover thumbnails, PDF manual badges, and save-state timestamps were parsed correctly.

### Step 4: Configure Network, Security & Optional APIs

- **Local-only vs. LAN Access:**
  - Leave **Bind LAN (0.0.0.0)** **OFF** (`127.0.0.1`) if only Android AI apps running directly on the AYN Thor will connect.
  - Turn **Bind LAN (0.0.0.0)** **ON** when connecting from a laptop/desktop (Claude Desktop, Claude Code, Cursor, VS Code, Windsurf, etc.) on the same Wi-Fi network.
- **Bearer API Token (Recommended on LAN):**
  - Tap the magic-wand button in **Optional Bearer API Token** on the **Settings** tab to generate a 48-character hex token.
  - If you change the **Port** or **Bind LAN** setting while the server is running, tap **Apply Pending Port / Bind (Restart Server)** in Settings.
- **IGDB API v4 *(optional)*:**
  1. Enable 2FA on a Twitch account and register a **Confidential** application at [dev.twitch.tv/console](https://dev.twitch.tv/console) (redirect URL `https://localhost` — Twitch requires `https://`, even though the `client_credentials` flow does not redirect there).
  2. Paste **Client ID** and **Client Secret** into ThorMCP **Settings** → tap **Test Connection**.
- **RomM Home Server *(optional)*:**
  - Enter your RomM **Base URL** (e.g. `http://192.168.1.50:8080`) plus **Username + Password** or an **OAuth2 Bearer Token** → tap **Test Connection**.
  - Once configured, `check_romm_server` is automatically registered on the live MCP server and `search_external_gamedb` marks matching home-server titles as `AVAILABLE_ON_ROMM`.

### AYN Thor Dual-Screen Workflow Tip

Keep **ThorMCP** open on the **3.92" bottom OLED screen** (showing live MCP tool-call logs, client count, and uptime) while asking an AI client to search your backlog, check save progress, or invoke `launch_game_on_device` to boot games straight into your standalone emulator or RetroArch on the **top screen**.

### Device Troubleshooting

- **Can't reach `http://<thor-ip>:8765/mcp` from PC:** Ensure both devices are on the same Wi-Fi SSID (client/AP isolation disabled on router), **Bind LAN (0.0.0.0)** is enabled, and test `curl http://<thor-ip>:8765/health` from your PC.
- **0 games found after scan:** Confirm **All Files Access** is granted and **ROMs Root Folder** points to the parent directory containing platform folders (e.g. `/storage/emulated/0/ROMs`, or `/storage/<SD-UUID>/ROMs` if stored on microSD).
- **RetroArch core not detected:** RetroArch stores `.so` cores internally by default unless configured; ThorMCP also inspects `<RetroArch>/playlists/*.lpl` and `<RetroArch>/config/<CoreName>/` automatically once you have opened or scanned a playlist in RetroArch.

---

## Connecting ThorMCP in Different Platforms & AI Clients

> **Quick tip:** On the ThorMCP **Dashboard**, tap **Copy JSON Config** to copy a pre-filled `mcpServers` block containing your live IP/port and Bearer token (if set).

ThorMCP exposes two MCP transports on the same port (default `8765`):

- **Streamable HTTP (Recommended):** `http://<host>:8765/mcp`
- **Legacy HTTP + SSE:** `http://<host>:8765/sse`
- **Health Check (no auth required):** `GET http://<host>:8765/health`

Replace `<THOR_IP>` with your handheld's LAN IP shown on the Dashboard (e.g. `192.168.1.42`) — or `127.0.0.1` for apps running on the AYN Thor itself — and replace `YOUR_TOKEN` with your Bearer token (omit the `Authorization` header if you left the token blank).

### 1. Google Antigravity (CLI, App & IDE)

#### Guided Setup Prompt (Paste into a Local Antigravity Session)

Open a **local** Antigravity CLI (`agy`), App, or IDE session on a machine on the same Wi-Fi network as your AYN Thor *(cloud `--remote-agent` sessions run in an isolated VM and cannot reach local LAN IPs)* and paste this prompt so Antigravity walks you through everything interactively:

````text
Please guide me step by step through setting up ThorMCP on my AYN Thor handheld and connecting it as an MCP server in Google Antigravity.

Rules for this setup:
- Walk me through ONE stage at a time, ask clearly for any values/preferences you need from me, and wait for my reply before moving to the next stage.
- Keep secrets safe: never commit Bearer tokens, Twitch secrets, or RomM credentials to git.

Walk through these 5 stages in order:

Stage 1 — App Install & Android Permissions
- Confirm whether I have ThorMCP installed via Obtainium (`https://github.com/bboti86/ThorMCP`) or GitHub Releases (`thormcp-v*.apk`).
- Verify I have completed on-device setup:
  1. Granted All Files Access (`MANAGE_EXTERNAL_STORAGE`) from the Dashboard banner.
  2. Allowed Notifications when enabling the server.
  3. Set Android Battery Usage for ThorMCP to Unrestricted and kept WakeLock & Wi-Fi Lock enabled in Settings.
  4. (Optional) Added the ThorMCP Quick Settings Tile or configured Boot Auto-Start.

Stage 2 — Storage Paths & Library Indexing
- Ask me for (and confirm defaults for):
  - Frontend Assets / Metadata folder(s) — supports RetroHrai!, ES-DE, LaunchBox, Pegasus, Daijishō (comma-separated for multiple; default: `/storage/emulated/0/RetroHrai`)
  - ROMs root folder — internal storage or microSD `/storage/<SD-UUID>/...` (default: `/storage/emulated/0/ROMs`)
  - RetroArch / Saves root folder (default: `/storage/emulated/0/RetroArch`)
  - Any Custom Emulator Packages (comma-separated Android package IDs) not already in the built-in catalog.
- Have me tap **Re-index** on the Dashboard and check the **Library** tab to confirm my games, covers, manuals, and save data were indexed cleanly.

Stage 3 — Server Network, Security & Startup
- Ask my preference for:
  - Local-only (`127.0.0.1`) vs. LAN binding (`0.0.0.0`) so my PC/CLI on the same Wi-Fi can connect.
  - Server Port (default `8765`).
  - Bearer API Token (recommend generating one with the magic-wand button in Settings when binding to LAN).
  - Whether to enable/disable `launch_game_on_device` in Settings.
- Remind me to tap Save + **Apply Pending Port / Bind (Restart Server)** if changing port or bind settings, then start the server.
- Ask me to paste either:
  - My Thor's **LAN MCP URL** (e.g. `http://10.0.0.x:8765/mcp`) and **Bearer Token**, OR
  - The output from **Copy JSON Config** on the ThorMCP Dashboard.

Stage 4 — Optional External Integrations (IGDB & RomM)
- Ask if I want to enable **IGDB API v4** (`search_external_gamedb`) and/or a self-hosted **RomM** server (`check_romm_server`):
  - If IGDB is wanted: guide me through enabling 2FA on Twitch, creating a **Confidential** app at `https://dev.twitch.tv/console` with OAuth Redirect URL `https://localhost` (Twitch requires `https://`), pasting Client ID + Client Secret into ThorMCP Settings, and tapping **Test Connection**.
  - If RomM is wanted: ask for/guide me to enter my RomM Base URL plus Username/Password or OAuth2 Bearer Token in ThorMCP Settings and tap **Test Connection**.

Stage 5 — Connect ThorMCP to Google Antigravity & Verify Live
- Ask whether I want ThorMCP registered **globally** (`~/.gemini/config/mcp_config.json`) or **workspace-only** (`.agents/mcp_config.json`).
- First verify network reachability with `curl -s http://<THOR_IP>:<PORT>/health` (troubleshooting same Wi-Fi SSID / router AP isolation / Bind LAN if unreachable).
- Register the Streamable HTTP endpoint (`/mcp`, NOT legacy `/sse`):
  - Global via CLI: `agy mcp add --type http -H "Authorization: Bearer <TOKEN>" thormcp http://<THOR_IP>:<PORT>/mcp` (omit `-H` if Bearer auth is blank), OR
  - Workspace `.agents/mcp_config.json`: write the `"mcpServers": { "thormcp": { "serverUrl": "...", "headers": { "Authorization": "Bearer ..." } } }` entry.
- Verify `thormcp` connects cleanly (`agy mcp list` or `/mcp` showing `✓ connected`).
- Run live smoke tests across:
  - `list_installed_emulators`
  - `thor://library/stats` and `thor://emulators/installed` resources
  - A sample `search_local_library` query
  - `search_external_gamedb` and/or `check_romm_server` (if configured in Stage 4)
- Report back a clear summary of indexed games, detected emulators, RetroArch cores, and any issues found.
````

#### Manual Quick Setup (CLI or `mcp_config.json`)

```bash
# Register globally in ~/.gemini/config/mcp_config.json (with Bearer token)
agy mcp add --type http \
  -H "Authorization: Bearer YOUR_TOKEN" \
  thormcp http://<THOR_IP>:8765/mcp

# Without Bearer token
agy mcp add --type http thormcp http://<THOR_IP>:8765/mcp

# Verify registration and check status inside agy with /mcp
agy mcp list
```

Or edit `~/.gemini/config/mcp_config.json` (global) / `<workspace>/.agents/mcp_config.json` (workspace-local) directly *(use Streamable HTTP `/mcp`; Antigravity requires `serverUrl` or `url` and does not use legacy `/sse`)*:

```json
{
  "mcpServers": {
    "thormcp": {
      "serverUrl": "http://<THOR_IP>:8765/mcp",
      "headers": {
        "Authorization": "Bearer YOUR_TOKEN"
      }
    }
  }
}
```

> **Tip:** To control your local LAN `agy` session (alongside ADB and `thormcp`) from a browser or phone, launch it with `agy --remote-control` (or run `/remote-control` inside `agy`).

### 2. Android On-Device AI Clients (Same Device)

For Android AI chat/agent apps installed on the AYN Thor (e.g. **Chatbox**, **ChatterUI**, **Cherry Studio Mobile**, **RikkaHub**, or **Termux**):

- **Transport / Type:** `Streamable HTTP` (or `HTTP` / `SSE` if the app only supports legacy SSE)
- **URL:** `http://127.0.0.1:8765/mcp` *(or `http://127.0.0.1:8765/sse` for legacy SSE-only clients)*
- **Headers:** `Authorization: Bearer YOUR_TOKEN` *(if enabled)*

### 3. Claude Code CLI (macOS, Linux, Windows)

```bash
# With Bearer token authentication (recommended on LAN)
claude mcp add --transport http thormcp http://<THOR_IP>:8765/mcp \
  --header "Authorization: Bearer YOUR_TOKEN"

# Without Bearer token
claude mcp add --transport http thormcp http://<THOR_IP>:8765/mcp
```

Verify connection inside Claude Code with `/mcp`.

### 4. Claude Desktop (macOS & Windows)

Claude Desktop's local `claude_desktop_config.json` primarily uses `stdio` entries (while remote connectors in Claude UI require HTTPS). To connect directly over your LAN HTTP without exposing your handheld to the internet, bridge via [`mcp-remote`](https://www.npmjs.com/package/mcp-remote) (requires Node.js 18+):

- **macOS:** `~/Library/Application Support/Claude/claude_desktop_config.json`
- **Windows:** `%APPDATA%\Claude\claude_desktop_config.json`

```json
{
  "mcpServers": {
    "thormcp": {
      "command": "npx",
      "args": [
        "-y",
        "mcp-remote",
        "http://<THOR_IP>:8765/mcp",
        "--allow-http",
        "--header",
        "Authorization:Bearer YOUR_TOKEN"
      ]
    }
  }
}
```

*(Note the no-space `Authorization:Bearer YOUR_TOKEN` syntax required by `mcp-remote`'s `--header` flag; omit `--header` and the token if auth is disabled, then restart Claude Desktop.)*

### 5. Cursor (macOS, Linux, Windows)

Add to `~/.cursor/mcp.json` (global) or `.cursor/mcp.json` (workspace):

```json
{
  "mcpServers": {
    "thormcp": {
      "url": "http://<THOR_IP>:8765/mcp",
      "headers": {
        "Authorization": "Bearer YOUR_TOKEN"
      }
    }
  }
}
```

### 6. VS Code (GitHub Copilot / Cline / Roo Code)

Add to `.vscode/mcp.json` (or VS Code User MCP settings):

```json
{
  "servers": {
    "thormcp": {
      "type": "http",
      "url": "http://<THOR_IP>:8765/mcp",
      "headers": {
        "Authorization": "Bearer YOUR_TOKEN"
      }
    }
  }
}
```

*(For **Cline** / **Roo Code** settings JSON, use `"mcpServers"` with `"type": "streamableHttp"` and `"url": "http://<THOR_IP>:8765/mcp"`.)*

### 7. Windsurf

Add to `~/.codeium/windsurf/mcp_config.json`:

```json
{
  "mcpServers": {
    "thormcp": {
      "serverUrl": "http://<THOR_IP>:8765/mcp",
      "headers": {
        "Authorization": "Bearer YOUR_TOKEN"
      }
    }
  }
}
```

### 8. Cherry Studio / LM Studio / Open WebUI

- **Cherry Studio (Desktop):** *Settings → MCP Servers → Add Server* → Type: **Streamable HTTP (`streamableHttp`)**, URL: `http://<THOR_IP>:8765/mcp`, Request Header `Authorization: Bearer YOUR_TOKEN`.
- **LM Studio (`~/.lmstudio/mcp.json`):** Use the standard `"mcpServers"` object with `"url": "http://<THOR_IP>:8765/mcp"` and `"headers"`.
- **Open WebUI:** *Admin Panel → Settings → External Tools* → Add **MCP (Streamable HTTP)** connection pointing to `http://<THOR_IP>:8765/mcp` with **Bearer** auth.

### 9. Cloud AI Clients (ChatGPT Connectors, Claude Web/Mobile)

Cloud-hosted AI clients cannot reach private `192.168.x.x` LAN addresses directly and require a public `https://` endpoint:

1. **Always set a strong Bearer API Token** in ThorMCP **Settings** before exposing the port outside your LAN.
2. Expose `http://127.0.0.1:8765` over HTTPS using **Tailscale Funnel** (`tailscale funnel 8765`) or a **Cloudflare Tunnel** (`cloudflared tunnel --url http://127.0.0.1:8765`) running in Termux or a LAN reverse proxy.
3. Register `https://<your-tunnel-domain>/mcp` with Bearer authentication in your cloud AI client.

### 10. Inspect & Test with MCP Inspector or `curl`

```bash
# Quick health check
curl -s http://<THOR_IP>:8765/health | jq

# Interactive browser inspector
npx -y @modelcontextprotocol/inspector
# Connect to: http://<THOR_IP>:8765/mcp (Transport: Streamable HTTP)
```

---

## MCP Tools & Resources Reference

### Tools

| Tool | Description | Inputs |
|---|---|---|
| `search_local_library` | FTS4 search across owned games on the AYN Thor | `query?`, `platform?`, `genre?`, `has_save_data?`, `limit?` |
| `get_local_game_details` | Full metadata, paths, save timestamps, and compatible emulators | `game_id?`, `title?` |
| `list_installed_emulators` | Installed standalone emulators and detected RetroArch cores | `platform?` |
| `search_external_gamedb` | Query IGDB v4 with local & RomM ownership tags | `query`, `platform?`, `genre?`, `similar_to?`, `exclude_owned?` |
| `check_romm_server` | Query self-hosted RomM `/api/roms` *(active when RomM is configured)* | `query`, `platform?` |
| `launch_game_on_device` | Launch a local ROM via Android emulator Intent *(toggleable)* | `game_id`, `emulator_package?` |

### Resources

| URI | MIME Type | Description |
|---|---|---|
| `thor://library/stats` | `application/json` | Total games per platform, played vs. backlog counts, and storage usage |
| `thor://emulators/installed` | `application/json` | Snapshot of detected emulator packages, mapped platforms, and RetroArch cores |

### Example Prompts

- *"What SNES or GBA RPGs on my AYN Thor have I not started yet (`has_save_data=false`)?"*
- *"Check `thor://library/stats` and summarize how much storage my PS2 and PSP libraries use."*
- *"Recommend 5 tactical RPGs on PSP similar to Tactics Ogre via IGDB that I don't already own on my handheld or RomM."*
- *"Launch Chrono Trigger on my AYN Thor using RetroArch."*

---

## Building Locally

Requirements: JDK 21 (or JDK 17+) and Android SDK (`compileSdk = 36`, `build-tools 35.0.0`).

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/thormcp-v0.1.2-debug.apk`.

---

## Obtainium & GitHub Releases Setup (Maintainers / Forks)

GitHub Actions (`.github/workflows/release.yml`) builds a deterministic signed release APK (`thormcp-v<version>.apk`) on every `v*.*.*` tag push or manual `workflow_dispatch`.

1. **Generate a release keystore once:**
   ```bash
   keytool -genkeypair -v \
     -keystore thormcp-release.jks \
     -alias thormcp \
     -keyalg RSA \
     -keysize 2048 \
     -validity 10000
   ```
2. **Base64-encode it without line wrapping:**
   - Linux: `base64 -w 0 thormcp-release.jks`
   - macOS: `base64 -i thormcp-release.jks | tr -d '\n'`
3. **Add the 4 Repository Secrets** (*Settings → Secrets and variables → Actions*):
   - `SIGNING_KEYSTORE_BASE64`
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS`
   - `KEY_PASSWORD`
4. **Tag and push a release:**
   ```bash
   git tag -a v0.1.0 -m "ThorMCP v0.1.0"
   git push origin v0.1.0
   ```

---

## License

Licensed under the **MIT License** — see [LICENSE](LICENSE) for details.
