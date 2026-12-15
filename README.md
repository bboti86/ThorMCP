<div align="center">
  <img src="docs/thormcp-icon.png" width="112" alt="ThorMCP Icon" />
  <h1>ThorMCP</h1>
  <p><strong>Your Personal AI Assistant Companion for Retro Gaming on the AYN Thor</strong></p>
  <p>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-38BDF8.svg" alt="MIT License" /></a>
    <img src="https://img.shields.io/badge/Android-13%2B-22C55E.svg" alt="Android 13+" />
    <a href="https://github.com/bboti86/ThorMCP/releases"><img src="https://img.shields.io/badge/Obtainium-Ready-0EA5E9.svg" alt="Obtainium Ready" /></a>
  </p>
</div>

**ThorMCP** runs a local **Model Context Protocol (MCP)** server directly on your **AYN Thor** (and Android 13+ gaming handhelds), letting desktop, CLI, and on-device AI assistants browse your ROM library, check save progress and per-game storage usage, inspect installed emulators, look up games on IGDB or your home RomM server, and launch games right on your handheld screen.

---

## Highlights

- **Designed for Dual-Screen Handhelds:** OLED-friendly dark interface tailored for the AYN Thor's **3.92" bottom screen** as well as standard 16:9 displays, plus a Quick Settings Tile and home-screen shortcuts (**Start Server**, **Re-index**, **Stop Server**).
- **Works with Major Android Frontends:** Automatically indexes **RetroHrai!**, **ES-DE**, **LaunchBox**, **Pegasus**, **Daijishō**, **Argosy Launcher**, **Beacon**, **RESET Collection**, and **RetroArch** playlists (including box art, PDF manuals, and scraped descriptions).
- **Smart Game Organization & Disk Space Tracking:** Covers **39 platforms** (NES through Switch, PS3, Xbox/360, Windows/Ports, PC Engine CD, Atari 2600/5200/7800), collapses multi-file folder bundles (Wii U, PS Vita, OpenMW, PS3) into single games, skips Switch update/DLC files, tracks **exact per-game disk space** (including multi-track `.cue`/`.m3u` discs and saves), and detects save files and save-state timestamps.
- **Standalone Emulator & RetroArch Core Awareness:** Detects **72 built-in emulators, native runners, and frontends** (including **Peanuts Native**, **Eden**, **Azahar**, **PPSSPP**, **AetherSX2/NetherSX2**, **ARMSX1/2/3**, **aPS3e**, **RPCSX**, **Dolphin**, **Cemu**, **Vita3K**, **OpenMW**, **RetroArch** 32/64-bit, and more), custom packages, and active RetroArch cores (`Gambatte`, `mGBA`, `Snes9x`, `Stella`, `a5200`, `ProSystem`, `Geargrafx`, etc.).
- **IGDB & Self-Hosted RomM Integration:** Search IGDB for recommendations (with automatic labels showing `OWNED_ON_DEVICE`, `AVAILABLE_ON_ROMM`, or `NOT_OWNED`), or query your home **RomM** library directly.
- **Launch Games from Chat:** Ask your AI assistant to boot any game on your device into a compatible emulator or RetroArch.
- **24/7 Multi-Device Companion Hub (`ThorMCP-Hub`):** Optionally sync one or multiple handhelds (`Device Name` + unique `Device ID`) with the companion Docker service [ThorMCP-Hub](https://github.com/bboti86/ThorMCP-Hub) so AI assistants can still search your libraries, disk usage, save activity, IGDB, and RomM even when handhelds are powered off.

---

## Install on Your Handheld

Every release ships a single signed APK (`thormcp-v<version>.apk`), so updates install cleanly without signature mismatches.

### Option A — Obtainium (Recommended for Auto-Updates)

1. Open **Obtainium** on your AYN Thor.
2. Tap **Add App**.
3. Paste the repository URL:
   ```text
   https://github.com/bboti86/ThorMCP
   ```
4. Obtainium automatically picks up GitHub Releases and selects `thormcp-v*.apk`.
5. Tap **Add** → **Install**.

### Option B — Manual APK Download

1. Open [GitHub Releases](https://github.com/bboti86/ThorMCP/releases) on your device.
2. Download the latest `thormcp-v*.apk` file and install it.

---

## On-Device Setup Guide (AYN Thor / Android 13+)

### Step 1: Grant Permissions & Keep Connections Alive

1. **All Files Access (Required):**
   - Open ThorMCP. On the **Dashboard** tab, tap **Grant Storage Permission**, turn on **Allow access to manage all files**, and return to the app.
2. **Notifications (Recommended):**
   - When toggling the server **ON** for the first time, allow Notifications so ThorMCP shows its live status notification with **Stop Server** and **Re-index Library** buttons.
3. **Display Over Other Apps / Overlay Permission (Needed for Instant Remote Launches):**
   - Tap **Grant Overlay Permission** on the **Dashboard** banner (or **Grant** under **MCP Tools & Indexing** in **Settings**) and enable **Allow display over other apps** for ThorMCP.
   - *Why this matters:* Android 13+ blocks background apps from opening emulators directly without this permission. With Overlay granted, AI launch commands open emulators immediately even while ThorMCP runs in the background; without it, ThorMCP posts a high-priority **"Tap to launch"** notification instead.
4. **Unrestricted Battery Usage (Recommended):**
   - Open **Android Settings → Apps → ThorMCP → App battery usage → Unrestricted**.
   - Keep **Acquire WakeLock & Wi-Fi Lock** enabled in ThorMCP **Settings** so long AI sessions don't disconnect when either screen dims.
5. **Quick Settings Tile & Shortcuts *(Optional)*:**
   - Pull down Quick Settings twice, tap **Edit**, and drag **ThorMCP** into your active tiles to toggle the server anywhere. You can also long-press the app icon for **Start Server**, **Re-index**, and **Stop Server** shortcuts.

### Step 2: Configure Folders & Index Your Library

1. Open the **Settings** tab.
2. Set your folders using the folder picker button, one-tap frontend preset chips, or by typing paths directly:
   - **Frontend Assets / Metadata Folder(s)** *(default: `/storage/emulated/0/RetroHrai`)* — supports **RetroHrai!**, **ES-DE** (`/storage/emulated/0/ES-DE`), **LaunchBox** (`/storage/emulated/0/LaunchBox`), **Pegasus** (`/storage/emulated/0/Pegasus`), **Daijishō**, etc. Comma-separate multiple folders if you use more than one frontend.
   - **ROMs Root Folder** *(default: `/storage/emulated/0/ROMs`)* — point this to your parent ROMs directory containing platform folders (`snes/`, `gba/`, `ps2/`, `ps3/`, `psp/`, `nds/`, `3ds/`, `gc/`, `wii/`, `wiiu/`, `switch/`, `xbox/`, `xbox360/`, `windows/`, `ports/`, `flash/`, `atari2600/`, `pcenginecd/`, etc.) or your microSD card path (`/storage/<SD-UUID>/ROMs`).
   - **RetroArch / Saves Root Folder** *(default: `/storage/emulated/0/RetroArch`)* — detects `.lpl` playlists, core configs, and `.srm`/`.state` save files. If your saves live in a custom folder (e.g. `/storage/emulated/0/Systems/Assets/RetroArch/Saves`), ThorMCP automatically checks sibling `RetroArch` folders and `/storage/emulated/0/RetroArch` too.
   - **Custom Emulator Packages** *(optional)* — comma-separated Android package IDs for niche or nightly emulators not in the built-in list.
3. Return to **Dashboard** and tap **Re-index**.
4. Open the **Library** tab to check your indexed games, cover art, PDF manual badges, game sizes, and save-state timestamps.

### Step 3: Configure Network, Security & Optional Services

- **Local-only vs. LAN Access:**
  - Turn **Bind LAN (`0.0.0.0`)** **OFF** (`127.0.0.1`) if only on-device Android AI apps will connect.
  - Turn **Bind LAN (`0.0.0.0`)** **ON** to connect from a laptop, desktop, or CLI (`Antigravity`, `Claude Code`, `Cursor`, `VS Code`, `Windsurf`, etc.) on the same Wi-Fi.
- **Bearer API Token *(Recommended on LAN)*:**
  - Tap the magic-wand button in **Optional Bearer API Token** to generate a random 48-character token.
  - Whenever you change **Port** or **Bind LAN** while running, tap **Apply Pending Port / Bind (Restart Server)**.
- **IGDB API v4 *(Optional)*:**
  1. Enable 2FA on a Twitch account and create a **Confidential** app at [dev.twitch.tv/console](https://dev.twitch.tv/console).
  2. Set the OAuth Redirect URL to `https://localhost` *(Twitch requires `https://` even though ThorMCP only uses server-to-server `client_credentials`)*.
  3. Paste **Client ID** and **Client Secret** in ThorMCP **Settings** → tap **Test Connection**.
- **RomM Home Server *(Optional)*:**
  - Enter your RomM **Base URL** (e.g. `http://192.168.1.50:8080`) and either **Username + Password** or an **OAuth2 Bearer Token** → tap **Test Connection**.
  - When configured, `check_romm_server` becomes available automatically and IGDB results flag games sitting on your RomM server as `AVAILABLE_ON_ROMM`.
- **Home Hub Sync *(Optional, Multi-Device 24/7 Mode)*:**
  - Want AI clients to still query your library, disk space, save timestamps, and emulators when your handheld is powered off or when using **multiple handhelds**? Run the companion Docker server **[ThorMCP-Hub](https://github.com/bboti86/ThorMCP-Hub)** on your homelab/NAS.
  - Under **Settings → HOME HUB SYNC (MULTI-DEVICE)**, set a friendly **Device Name** (e.g. `AYN Thor`), keep or customize your unique **Device ID**, enter your **ThorMCP-Hub Base URL** (e.g. `http://192.168.1.50:8765`) and **Hub Sync / Bearer Token**, then tap **Test Connection** and **Sync Now**.
  - Leave **Auto-Sync After Index** ON so ThorMCP pushes gzipped delta snapshots automatically after every scan (and responds to Hub pull requests via `/api/sync/snapshot`).

### Dual-Screen Tip (AYN Thor)

Keep **ThorMCP** open on your **3.92" bottom OLED screen** to watch live MCP requests, uptime, and connected clients while asking your AI assistant to check your backlog, find big games to clear storage, or boot a game straight onto the **top screen**.

---

## 24/7 Offline & Multi-Device Mode (Docker Companion: ThorMCP-Hub)

Running a single handheld locally is great while the device is awake on your desk. When you want **24/7 availability** or **more than one Android handheld**, pair ThorMCP with **[ThorMCP-Hub](https://github.com/bboti86/ThorMCP-Hub)** — a lightweight Python Docker service that runs continuously on your homelab or NAS:

- **24/7 Offline Library Access:** Query all of your indexed games, saves, per-game disk sizes, and emulators even while your AYN Thor is powered off or in sleep mode.
- **Unified Multi-Device Aggregation:** Sync multiple Android handhelds (`AYN Thor`, `Odin 2`, `Retroid Pocket`, etc.) into one Hub endpoint (`search_local_library`, `get_local_game_details`, `other_device_copies`, `owned_devices`, or filter any call by `device_id`).
- **Live Launch Proxying with Graceful Offline Handling:** When your handheld is awake on Wi-Fi, `launch_game_on_device` through the Hub transparently forwards to your handheld and boots the game; when asleep, it returns a clean `device_offline` status instead of timing out.
- **Direct 24/7 IGDB & RomM Lookups:** Run `search_external_gamedb` and `check_romm_server` on the homelab 24/7 with multi-device ownership cross-checks.

### How Your Handheld & Docker Hub Find Each Other

1. Deploy **ThorMCP-Hub** at a stable homelab IP or HTTPS hostname (e.g. `http://192.168.1.50:8765` or `https://thormcp.home.example.org`) and enter that URL once in **ThorMCP → Settings → HOME HUB SYNC (MULTI-DEVICE)**.
2. Whenever ThorMCP syncs (automatically after library scans or when tapping **Sync Now** / Dashboard **Sync Hub**), it pushes a gzipped snapshot containing its `device_id`, `device_name`, and current Wi-Fi `lan_mcp_url` (`http://<wifi-ip>:8765/mcp`).
3. The Hub stores that address for background `/health` checks, on-demand pull syncs (`sync_device_now`), and live launch proxying — automatically tracking Wi-Fi DHCP IP changes without requiring mDNS/multicast.

### Quick Docker Compose Setup

Create a `docker-compose.yml` + `.env` on your Docker host (using the prebuilt multi-arch `linux/amd64` + `linux/arm64` image) and grant write ownership to container UID/GID `999:999`:

```bash
mkdir -p thormcp-hub/data && cd thormcp-hub
sudo chown -R 999:999 data
cat > .env <<'EOF'
HUB_PORT=8765
HUB_BEARER_TOKEN=your-secret-hub-bearer-token
HUB_SYNC_TOKEN=your-secret-hub-sync-token
ALLOWED_HOSTS=*
EOF
```

```yaml
# docker-compose.yml
services:
  thormcp-hub:
    image: ghcr.io/bboti86/thormcp-hub:latest
    container_name: thormcp-hub
    restart: unless-stopped
    ports:
      - "8765:8765"
    env_file:
      - .env
    volumes:
      - ./data:/data
```

```bash
docker compose up -d
curl -s http://127.0.0.1:8765/health
```

> **Homelab Stack (Docker Swarm, NFS, Traefik v3 & Authentik ForwardAuth):** See **[ThorMCP-Hub](https://github.com/bboti86/ThorMCP-Hub)** and its ready-to-use [`docker-compose.swarm.yml`](https://github.com/bboti86/ThorMCP-Hub/blob/main/docker-compose.swarm.yml). Keep SQLite single-writer with `replicas: 1` + `update_config.order: stop-first`, set `HUB_SQLITE_JOURNAL_MODE=DELETE` if `/data` sits on NFS, set Traefik `flushinterval=-1` on Streamable HTTP/SSE routes, and bypass Authentik ForwardAuth on `^/(mcp|sse|messages|api/sync|api/devices|health)(/.*)?$`.

### Enabling Live Remote Launches & Pull Sync (Hub → Handheld)

If you set a Bearer API Token on your handheld (recommended on LAN), register that handheld token on the Hub using its zero-restart live API (persisted in SQLite):

```bash
curl -X PUT https://thormcp.home.example.org/api/devices/<device_id>/token \
  -H "Authorization: Bearer YOUR_HUB_SYNC_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"bearer_token":"YOUR_HANDHELD_BEARER_TOKEN"}'
```

*(Alternatively, set `DEVICE_TOKENS_JSON={"<device_id>":"YOUR_HANDHELD_BEARER_TOKEN"}` in the Hub's `.env`.)*

### Pairing Your Handheld

1. Open **ThorMCP → Settings → HOME HUB SYNC (MULTI-DEVICE)**.
2. Set a friendly **Device Name** (e.g. `AYN Thor`), verify your auto-generated unique **Device ID**, enter your **ThorMCP-Hub Base URL** (`http://192.168.1.50:8765` or `https://thormcp.home.example.org`), and paste your **Hub Sync / Bearer Token**.
3. Keep **Auto-Sync After Index** enabled so compressed snapshot updates push automatically whenever your library changes.
4. Tap **Test Connection**, then tap **Sync Now** (or use **Sync Hub** on the **Dashboard**, where status badges show `HUB READY`, `HUB SYNCING`, `HUB SYNCED`, or `HUB ERROR`).

---

## Connecting AI Clients

> **Quick tip:** On the **Dashboard** tab, tap **Copy JSON Config** to copy a ready-to-paste `mcpServers` block using your handheld's live IP, port, and Bearer token. All client configs below work identically against **ThorMCP-Hub** (`http://<HOMELAB_IP>:8765/mcp` or `https://thormcp.home.example.org/mcp` using `HUB_BEARER_TOKEN`).

ThorMCP listens on one port (default `8765`) for both transports:

- **Streamable HTTP *(Recommended)*:** `http://<THOR_IP>:8765/mcp`
- **Legacy HTTP + SSE:** `http://<THOR_IP>:8765/sse`
- **Health Check *(No auth required)*:** `GET http://<THOR_IP>:8765/health`

Replace `<THOR_IP>` with your handheld's LAN IP shown on the Dashboard (or `127.0.0.1` for apps on the same device), and replace `YOUR_TOKEN` with your Bearer token (omit the `Authorization` header if left blank). If connecting via `ThorMCP-Hub`, replace the URL and token with your Hub endpoint and `HUB_BEARER_TOKEN`.

### 1. Google Antigravity (CLI, App & IDE)

#### Guided Setup Prompt (Paste into a Local Antigravity Session)

Open a **local** Antigravity CLI (`agy`), App, or IDE session on the same Wi-Fi network as your AYN Thor *(cloud `--remote-agent` sessions cannot reach local LAN IPs unless routed through `ThorMCP-Hub` over HTTPS)* and paste this prompt for interactive step-by-step setup:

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
  3. Granted Overlay ("Display over other apps") permission from the Dashboard/Settings so remote launches can start emulators immediately while ThorMCP is in the background.
  4. Set Android Battery Usage for ThorMCP to Unrestricted and kept WakeLock & Wi-Fi Lock enabled in Settings.
  5. (Optional) Added the ThorMCP Quick Settings Tile or configured Boot Auto-Start.

Stage 2 — Storage Paths & Library Indexing
- Ask me for (and confirm defaults for):
  - Frontend Assets / Metadata folder(s) — supports RetroHrai!, ES-DE, LaunchBox, Pegasus, Daijishō (comma-separated for multiple; default: `/storage/emulated/0/RetroHrai`)
  - ROMs root folder — internal storage or microSD `/storage/<SD-UUID>/...` (default: `/storage/emulated/0/ROMs`)
  - RetroArch / Saves root folder (default: `/storage/emulated/0/RetroArch`)
  - Any Custom Emulator Packages (comma-separated Android package IDs) not already in the built-in catalog.
- Have me tap **Re-index** on the Dashboard and check the **Library** tab to confirm my games, covers, manuals, sizes, and save data were indexed cleanly.

Stage 3 — Server Network, Security & Startup
- Ask my preference for:
  - Local-only (`127.0.0.1`) vs. LAN binding (`0.0.0.0`) so my PC/CLI on the same Wi-Fi can connect.
  - Server Port (default `8765`).
  - Bearer API Token (recommend generating one with the magic-wand button in Settings when binding to LAN).
  - Whether to enable/disable `launch_game_on_device` in Settings.
- Remind me to tap **Apply Pending Port / Bind (Restart Server)** if changing port or bind settings, then start the server.
- Ask me to paste either:
  - My Thor's **LAN MCP URL** (e.g. `http://192.168.1.42:8765/mcp`) and **Bearer Token**, OR
  - The output from **Copy JSON Config** on the ThorMCP Dashboard.

Stage 4 — Optional External Integrations (IGDB, RomM & ThorMCP-Hub)
- Ask if I want to enable **IGDB API v4** (`search_external_gamedb`), a self-hosted **RomM** server (`check_romm_server`), and/or **ThorMCP-Hub** (24/7 Docker companion for offline + multi-device queries):
  - If IGDB is wanted: guide me through enabling 2FA on Twitch, creating a **Confidential** app at `https://dev.twitch.tv/console` with OAuth Redirect URL `https://localhost` (Twitch requires `https://`), pasting Client ID + Client Secret into ThorMCP Settings, and tapping **Test Connection**.
  - If RomM is wanted: ask for/guide me to enter my RomM Base URL plus Username/Password or OAuth2 Bearer Token in ThorMCP Settings and tap **Test Connection**.
  - If ThorMCP-Hub is wanted: ask for my Hub Base URL (`http://<homelab-ip>:8765` or `https://<hub-domain>`) and `HUB_SYNC_TOKEN` (plus Device Name/ID in **Settings → HOME HUB SYNC**), tap **Test Connection** + **Sync Now**, and optionally register my handheld's Bearer token on the Hub (`PUT /api/devices/<device_id>/token`) so pull sync and live launch proxying work end-to-end.

Stage 5 — Connect ThorMCP to Google Antigravity & Verify Live
- Ask whether I want Antigravity connected directly to my handheld (`http://<THOR_IP>:<PORT>/mcp`) or to **ThorMCP-Hub** (`https://<HUB_DOMAIN>/mcp` / `http://<HOMELAB_IP>:8765/mcp`), and whether to register it **globally** (`~/.gemini/config/mcp_config.json`) or **workspace-only** (`.agents/mcp_config.json`).
- First verify network reachability with `curl -s http://<TARGET_HOST>/health` (troubleshooting same Wi-Fi SSID / router AP isolation / Bind LAN if unreachable).
- Register the Streamable HTTP endpoint (`/mcp`, NOT legacy `/sse`):
  - Global via CLI: `agy mcp add --type http -H "Authorization: Bearer <TOKEN>" thormcp <MCP_URL>` (omit `-H` if Bearer auth is blank), OR
  - Workspace `.agents/mcp_config.json`: write the `"mcpServers": { "thormcp": { "serverUrl": "...", "headers": { "Authorization": "Bearer ..." } } }` entry.
- Verify `thormcp` connects cleanly (`agy mcp list` or `/mcp` showing `✓ connected`).
- Run live smoke tests across:
  - `list_installed_emulators` (both unfiltered and platform-filtered)
  - `thor://library/stats` and `thor://emulators/installed` resources (plus `thor://devices` / `list_devices` if using ThorMCP-Hub)
  - `search_local_library` (including `sort_by: "size_desc"`) and `get_local_game_details`
  - `search_external_gamedb` and/or `check_romm_server` (if configured in Stage 4)
- Report back a clear summary of indexed games, storage usage, detected emulators, RetroArch cores, and any issues found.
````

#### Manual Quick Setup (CLI or `mcp_config.json`)

```bash
# Register globally in ~/.gemini/config/mcp_config.json (with Bearer token)
agy mcp add --type http \
  -H "Authorization: Bearer YOUR_TOKEN" \
  thormcp http://<THOR_IP>:8765/mcp

# Without Bearer token
agy mcp add --type http thormcp http://<THOR_IP>:8765/mcp

# Verify registration (and check status inside agy with /mcp)
agy mcp list
```

Or edit `~/.gemini/config/mcp_config.json` (global) / `.agents/mcp_config.json` (workspace-local) directly *(Antigravity requires Streamable HTTP `/mcp` with `serverUrl` or `url`, not legacy `/sse`)*:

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

For Android AI apps running directly on the AYN Thor (e.g. **Chatbox**, **ChatterUI**, **Cherry Studio Mobile**, **RikkaHub**, or **Termux**):

- **Transport / Type:** `Streamable HTTP` *(or `SSE` if the app only supports legacy SSE)*
- **URL:** `http://127.0.0.1:8765/mcp` *(or `http://127.0.0.1:8765/sse`)*
- **Headers:** `Authorization: Bearer YOUR_TOKEN` *(if enabled)*

### 3. Claude Code CLI (macOS, Linux, Windows)

```bash
# With Bearer token authentication
claude mcp add --transport http thormcp http://<THOR_IP>:8765/mcp \
  --header "Authorization: Bearer YOUR_TOKEN"

# Without Bearer token
claude mcp add --transport http thormcp http://<THOR_IP>:8765/mcp
```

Verify inside Claude Code with `/mcp`.

### 4. Claude Desktop (macOS & Windows)

Claude Desktop's local `claude_desktop_config.json` uses `stdio` servers (while web connectors require HTTPS). To connect directly over your LAN HTTP without exposing your handheld publicly, bridge via [`mcp-remote`](https://www.npmjs.com/package/mcp-remote) (requires Node.js 18+):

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

*(Note the no-space `Authorization:Bearer YOUR_TOKEN` format required by `mcp-remote`'s `--header` flag; omit `--header` and the token if auth is disabled, then restart Claude Desktop.)*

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

- **Cherry Studio (Desktop):** *Settings → MCP Servers → Add Server* → Type: **Streamable HTTP (`streamableHttp`)**, URL: `http://<THOR_IP>:8765/mcp`, Header: `Authorization: Bearer YOUR_TOKEN`.
- **LM Studio (`~/.lmstudio/mcp.json`):** Use the standard `"mcpServers"` object with `"url": "http://<THOR_IP>:8765/mcp"` and `"headers"`.
- **Open WebUI:** *Admin Panel → Settings → External Tools* → Add **MCP (Streamable HTTP)** pointing to `http://<THOR_IP>:8765/mcp` with **Bearer** auth.

### 9. Home Assistant (MCP Client & Assist Voice Commands)

You can connect your handheld library and game launcher to **Home Assistant** for smart-home voice control (`"Hey Nabu"` / Voice Preview Edition / Companion App Assist widget):

- **Recommended — Pair via 24/7 `ThorMCP-Hub`:** Home Assistant's MCP Client stays connected persistently and refreshes tools every 30 minutes, so connecting it to **`ThorMCP-Hub`** keeps voice queries working even when your handheld is asleep, while still proxying `launch_game_on_device` live whenever the handheld is awake. *(Pointing directly at `http://<THOR_IP>:8765/mcp` also works while your handheld stays powered on.)*
- **Use the right integration:** Install **`Model Context Protocol Client`** (`mcp`) in Home Assistant — *not* `Model Context Protocol` (`mcp_server`, which exposes Home Assistant to external AI apps).
- **Bearer token note:** Home Assistant's built-in **Model Context Protocol Client** UI currently supports no-auth URLs or OAuth 2.0 (on `401`) without a static `Authorization: Bearer` header field. Either place an IP-restricted header-injecting reverse proxy in front of `ThorMCP-Hub` (recommended — see the full Traefik v3 snippet in **[ThorMCP-Hub's Home Assistant guide](https://github.com/bboti86/ThorMCP-Hub#home-assistant-integration-mcp--voice-commands)**) or leave Bearer auth blank only on a strictly private, firewalled LAN.

Quick steps in Home Assistant:

1. **Add MCP Client:** Go to **Settings → Devices & services → Add Integration → Model Context Protocol Client**, enter your Hub or handheld URL (`https://thormcp-ha.home.example.org/mcp` or `http://<THOR_IP>:8765/mcp`), and submit.
2. **Allow tools in your AI agent:** In **Settings → Devices & services**, open your tool-capable conversation agent (**OpenAI**, **Google Generative AI**, **Anthropic**, or local **Ollama**), click the cogwheel, and enable **ThorMCP** / **ThorMCP-Hub** under **AI tools** alongside **Device control**. Instruct the agent to keep spoken answers concise and resolve `game_id` via `search_local_library` before calling `launch_game_on_device`.
3. **Configure Assist Voice Pipeline:** Under **Settings → Voice assistants**, select that AI conversation agent, turn **Prefer handling commands locally** **ON** (so lights/switches stay instant and local), pick an open-vocabulary Speech-to-Text engine (**Whisper** or Home Assistant Cloud rather than fixed Speech-to-Phrase), and pick **Piper** or Cloud TTS.
4. **Try voice commands:**
   - *"Which games on my AYN Thor use the most storage?"*
   - *"Launch Super Mario World on my AYN Thor."* *(Grant **Overlay** permission on the handheld so voice launches boot right on screen.)*
   - *"Dim the living room lights and launch Chrono Trigger on my AYN Thor."*

### 10. Cloud AI Clients (ChatGPT Connectors, Claude Web/Mobile)

Cloud AI services cannot reach private LAN IPs directly and require HTTPS:

- **Recommended (24/7, No Handheld Port Exposure):** Deploy **[ThorMCP-Hub](https://github.com/bboti86/ThorMCP-Hub)** behind **Traefik HTTPS** (see `docker-compose.swarm.yml`) with a strong `HUB_BEARER_TOKEN`, and register `https://<your-hub-domain>/mcp`. Your handheld only pushes updates to the Hub on your LAN and does not need to stay awake or be tunneled directly.
- **Direct Handheld Tunnel:** If connecting straight to the handheld without the Hub:
  1. **Set a strong Bearer API Token** in ThorMCP **Settings** before exposing the server externally.
  2. Tunnel `http://127.0.0.1:8765` over HTTPS via **Tailscale Funnel** (`tailscale funnel 8765`) or a **Cloudflare Tunnel** (`cloudflared tunnel --url http://127.0.0.1:8765`).
  3. Register `https://<your-tunnel-domain>/mcp` with Bearer auth in your client.

### 11. Quick Connection Test (`curl` & MCP Inspector)

```bash
# Quick health check
curl -s http://<THOR_IP>:8765/health | jq

# Interactive browser inspector
npx -y @modelcontextprotocol/inspector
# Connect to: http://<THOR_IP>:8765/mcp (Transport: Streamable HTTP)
```

---

## What You Can Ask & MCP Reference

### Tools

| Tool | What It Does | Inputs |
|---|---|---|
| `search_local_library` | Search owned games on your handheld by keyword, platform, genre, or save status; includes per-game disk sizes (`file_size_bytes`, `file_size_mb`) and sorting | `query?`, `platform?`, `genre?`, `has_save_data?`, `sort_by?` (`default`, `size_desc`, `size_asc`, `title`, `last_played`), `limit?` |
| `get_local_game_details` | Full metadata, ROM path, ROM + save disk usage (`total_disk_bytes`, `total_disk_mb`), cover art/manual paths, save timestamps, and compatible emulators | `game_id?`, `title?` |
| `list_installed_emulators` | Installed emulators and detected RetroArch cores (returns launchers when unfiltered, or strictly compatible emulators/cores when filtered by `platform`) | `platform?` |
| `search_external_gamedb` | Query IGDB v4 with platform-aware `OWNED_ON_DEVICE`, `AVAILABLE_ON_ROMM`, and `NOT_OWNED` badges | `query`, `platform?`, `genre?`, `similar_to?`, `exclude_owned?` |
| `check_romm_server` | Search your home RomM library and cross-check platform ownership *(enabled when RomM is configured)* | `query`, `platform?` |
| `launch_game_on_device` | Launch a local game in a compatible emulator or RetroArch, or post a tap-to-launch notification if backgrounded without Overlay permission *(toggleable)* | `game_id`, `emulator_package?` |

### Resources

| URI | Description |
|---|---|
| `thor://library/stats` | Total indexed games, played vs. backlog counts, and total/per-platform disk usage (`storage_bytes` & `storage_mb`) |
| `thor://emulators/installed` | Snapshot of detected emulator/launcher packages, supported platforms, `retroarch_base_path`, and RetroArch cores |

### Example Prompts

- *"Which 10 games on my AYN Thor use the most disk space (`sort_by=size_desc`)?"*
- *"How much total storage is Super Mario World using, including save files?"*
- *"What SNES or GBA RPGs on my AYN Thor have I not started yet (`has_save_data=false`)?"*
- *"Check `thor://library/stats` and summarize how much space my Switch, PS2, and PSP libraries use."*
- *"Recommend 5 tactical RPGs on PSP similar to Tactics Ogre via IGDB that I don't own on my handheld or RomM."*
- *"Launch Chrono Trigger on my AYN Thor using RetroArch."*

---

## Troubleshooting

- **Can't reach `http://<thor-ip>:8765/mcp` from PC:** Confirm both devices are on the same Wi-Fi SSID (router client/AP isolation disabled), **Bind LAN (`0.0.0.0`)** is ON, and `curl http://<thor-ip>:8765/health` responds. If you changed Port or Bind settings while running, tap **Apply Pending Port / Bind (Restart Server)**.
- **`launch_game_on_device` posts a notification instead of opening the game immediately:** Grant **Display over other apps** (Overlay) permission to ThorMCP via the Dashboard banner or Settings (`LAUNCH READY` badge will turn green).
- **0 games found after scan:** Ensure **All Files Access** is granted and **ROMs Root Folder** points to the parent directory containing system folders (`/storage/emulated/0/ROMs` or `/storage/<SD-UUID>/ROMs`).
- **RetroArch core not listed:** RetroArch only creates `.so` files in public storage if configured; ThorMCP also detects cores from `<RetroArch>/playlists/*.lpl`, `<RetroArch>/config/<CoreName>/`, and core-named save folders (`Saves/<CoreName>/`) once you have opened or scanned a game in RetroArch.
- **Twitch error `Redirect URIs must use HTTPS protocol`:** Use `https://localhost` when creating your Twitch Developer app for IGDB.
- **`HUB ERROR` or HTML redirect (`302`) during Home Hub Sync:** Verify **Hub Sync / Bearer Token** matches `HUB_SYNC_TOKEN` (or `HUB_BEARER_TOKEN` if unset), and ensure any reverse proxy / Authentik ForwardAuth bypasses `/api/sync`, `/api/devices`, `/mcp`, `/sse`, `/messages`, and `/health`.
- **Hub pull sync (`sync_device_now`) or remote launch proxy returns `401 Unauthorized`:** Register your handheld's local Bearer token on `ThorMCP-Hub` via `PUT /api/devices/<device_id>/token` (or `DEVICE_TOKENS_JSON`).
- **`launch_game_on_device` via Hub returns `device_offline`:** Expected whenever the handheld is asleep, powered off, or ThorMCP is stopped; library, save, IGDB, and RomM tools on the Hub remain available 24/7.

---

## Architecture, Building & Contributing

For system diagrams, database/indexing internals, package details, local Gradle build & unit-test commands, and GitHub Actions release signing instructions for maintainers/forks, see **[Technical Architecture & Development Guide](docs/ARCHITECTURE.md)**.

---

## License

Licensed under the **MIT License** — see [LICENSE](LICENSE) for details.
