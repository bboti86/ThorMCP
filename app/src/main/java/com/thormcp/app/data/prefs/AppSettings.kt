package com.thormcp.app.data.prefs

interface SettingsProvider {
    suspend fun getCurrentSettings(): AppSettings
}

data class AppSettings(
    val port: Int = DEFAULT_PORT,
    val bindToLan: Boolean = true,
    val bearerToken: String = "",
    val retroHraiAssetsPath: String = DEFAULT_RETROHRAI_PATH,
    val romsRootPath: String = DEFAULT_ROMS_PATH,
    val savesRootPath: String = DEFAULT_SAVES_PATH,
    val customEmulatorPackages: String = "",
    val igdbClientId: String = "",
    val igdbClientSecret: String = "",
    val rommBaseUrl: String = "",
    val rommUsername: String = "",
    val rommPassword: String = "",
    val rommApiToken: String = "",
    val allowLaunchTool: Boolean = true,
    val keepWakeAndWifiLock: Boolean = true,
    val autoStartOnBoot: Boolean = false,
    val periodicReindexEnabled: Boolean = true,
) {
    val bindAddress: String
        get() = if (bindToLan) "0.0.0.0" else "127.0.0.1"

    val isIgdbConfigured: Boolean
        get() = igdbClientId.isNotBlank() && igdbClientSecret.isNotBlank()

    val isRommConfigured: Boolean
        get() = rommBaseUrl.isNotBlank() &&
            (rommApiToken.isNotBlank() || (rommUsername.isNotBlank() && rommPassword.isNotBlank()))

    val frontendAssetsPathList: List<String>
        get() = retroHraiAssetsPath
            .split(',', '\n', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    val customEmulatorPackageList: List<String>
        get() = customEmulatorPackages
            .split(',', '\n', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    companion object {
        const val DEFAULT_PORT = 8765
        const val DEFAULT_RETROHRAI_PATH = "/storage/emulated/0/RetroHrai"
        const val DEFAULT_ROMS_PATH = "/storage/emulated/0/ROMs"
        const val DEFAULT_SAVES_PATH = "/storage/emulated/0/RetroArch"
    }
}
