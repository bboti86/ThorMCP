package com.thormcp.app.data.prefs

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.security.SecureRandom

private val Context.thorDataStore: DataStore<Preferences> by preferencesDataStore(name = "thormcp_settings")

class SettingsRepository(private val context: Context) : SettingsProvider {

    private object Keys {
        val PORT = intPreferencesKey("server_port")
        val BIND_TO_LAN = booleanPreferencesKey("bind_to_lan")
        val BEARER_TOKEN = stringPreferencesKey("bearer_token")
        val RETROHRAI_ASSETS_PATH = stringPreferencesKey("retrohrai_assets_path")
        val ROMS_ROOT_PATH = stringPreferencesKey("roms_root_path")
        val SAVES_ROOT_PATH = stringPreferencesKey("saves_root_path")
        val CUSTOM_EMULATOR_PACKAGES = stringPreferencesKey("custom_emulator_packages")
        val IGDB_CLIENT_ID = stringPreferencesKey("igdb_client_id")
        val IGDB_CLIENT_SECRET = stringPreferencesKey("igdb_client_secret")
        val ROMM_BASE_URL = stringPreferencesKey("romm_base_url")
        val ROMM_USERNAME = stringPreferencesKey("romm_username")
        val ROMM_PASSWORD = stringPreferencesKey("romm_password")
        val ROMM_API_TOKEN = stringPreferencesKey("romm_api_token")
        val ALLOW_LAUNCH_TOOL = booleanPreferencesKey("allow_launch_tool")
        val KEEP_WAKE_AND_WIFI_LOCK = booleanPreferencesKey("keep_wake_and_wifi_lock")
        val AUTO_START_ON_BOOT = booleanPreferencesKey("auto_start_on_boot")
        val PERIODIC_REINDEX_ENABLED = booleanPreferencesKey("periodic_reindex_enabled")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val HUB_BASE_URL = stringPreferencesKey("hub_base_url")
        val HUB_API_TOKEN = stringPreferencesKey("hub_api_token")
        val AUTO_SYNC_TO_HUB = booleanPreferencesKey("auto_sync_to_hub")
    }

    val settingsFlow: Flow<AppSettings> = context.thorDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            AppSettings(
                port = (prefs[Keys.PORT] ?: AppSettings.DEFAULT_PORT).coerceIn(1024, 65535),
                bindToLan = prefs[Keys.BIND_TO_LAN] ?: true,
                bearerToken = prefs[Keys.BEARER_TOKEN] ?: "",
                retroHraiAssetsPath = prefs[Keys.RETROHRAI_ASSETS_PATH]
                    ?: AppSettings.DEFAULT_RETROHRAI_PATH,
                romsRootPath = prefs[Keys.ROMS_ROOT_PATH] ?: AppSettings.DEFAULT_ROMS_PATH,
                savesRootPath = prefs[Keys.SAVES_ROOT_PATH] ?: AppSettings.DEFAULT_SAVES_PATH,
                customEmulatorPackages = prefs[Keys.CUSTOM_EMULATOR_PACKAGES] ?: "",
                igdbClientId = prefs[Keys.IGDB_CLIENT_ID] ?: "",
                igdbClientSecret = prefs[Keys.IGDB_CLIENT_SECRET] ?: "",
                rommBaseUrl = prefs[Keys.ROMM_BASE_URL] ?: "",
                rommUsername = prefs[Keys.ROMM_USERNAME] ?: "",
                rommPassword = prefs[Keys.ROMM_PASSWORD] ?: "",
                rommApiToken = prefs[Keys.ROMM_API_TOKEN] ?: "",
                allowLaunchTool = prefs[Keys.ALLOW_LAUNCH_TOOL] ?: true,
                keepWakeAndWifiLock = prefs[Keys.KEEP_WAKE_AND_WIFI_LOCK] ?: true,
                autoStartOnBoot = prefs[Keys.AUTO_START_ON_BOOT] ?: false,
                periodicReindexEnabled = prefs[Keys.PERIODIC_REINDEX_ENABLED] ?: true,
                deviceId = prefs[Keys.DEVICE_ID] ?: "",
                deviceName = prefs[Keys.DEVICE_NAME] ?: "",
                hubBaseUrl = prefs[Keys.HUB_BASE_URL] ?: "",
                hubApiToken = prefs[Keys.HUB_API_TOKEN] ?: "",
                autoSyncToHub = prefs[Keys.AUTO_SYNC_TO_HUB] ?: true,
            )
        }

    override suspend fun getCurrentSettings(): AppSettings = settingsFlow.first()

    suspend fun ensureDeviceIdentityInitialized() {
        val current = getCurrentSettings()
        if (current.deviceId.isNotBlank() && current.deviceName.isNotBlank()) return

        val model = Build.MODEL?.trim().orEmpty().ifEmpty { "Android Handheld" }
        val suffixBytes = ByteArray(3)
        SecureRandom().nextBytes(suffixBytes)
        val suffix = suffixBytes.joinToString("") { "%02x".format(it) }

        context.thorDataStore.edit { prefs ->
            if (prefs[Keys.DEVICE_ID].isNullOrBlank()) {
                prefs[Keys.DEVICE_ID] = DeviceIdentityDefaults.generateDeviceId(model, suffix)
            }
            if (prefs[Keys.DEVICE_NAME].isNullOrBlank()) {
                prefs[Keys.DEVICE_NAME] = model
            }
        }
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        val current = getCurrentSettings()
        val updated = transform(current)
        context.thorDataStore.edit { prefs ->
            prefs[Keys.PORT] = updated.port.coerceIn(1024, 65535)
            prefs[Keys.BIND_TO_LAN] = updated.bindToLan
            prefs[Keys.BEARER_TOKEN] = updated.bearerToken.trim()
            prefs[Keys.RETROHRAI_ASSETS_PATH] = updated.retroHraiAssetsPath.trim()
            prefs[Keys.ROMS_ROOT_PATH] = updated.romsRootPath.trim()
            prefs[Keys.SAVES_ROOT_PATH] = updated.savesRootPath.trim()
            prefs[Keys.CUSTOM_EMULATOR_PACKAGES] = updated.customEmulatorPackages.trim()
            prefs[Keys.IGDB_CLIENT_ID] = updated.igdbClientId.trim()
            prefs[Keys.IGDB_CLIENT_SECRET] = updated.igdbClientSecret.trim()
            prefs[Keys.ROMM_BASE_URL] = updated.rommBaseUrl.trim().trimEnd('/')
            prefs[Keys.ROMM_USERNAME] = updated.rommUsername.trim()
            prefs[Keys.ROMM_PASSWORD] = updated.rommPassword
            prefs[Keys.ROMM_API_TOKEN] = updated.rommApiToken.trim()
            prefs[Keys.ALLOW_LAUNCH_TOOL] = updated.allowLaunchTool
            prefs[Keys.KEEP_WAKE_AND_WIFI_LOCK] = updated.keepWakeAndWifiLock
            prefs[Keys.AUTO_START_ON_BOOT] = updated.autoStartOnBoot
            prefs[Keys.PERIODIC_REINDEX_ENABLED] = updated.periodicReindexEnabled
            prefs[Keys.DEVICE_ID] = updated.deviceId.trim()
            prefs[Keys.DEVICE_NAME] = updated.deviceName.trim()
            prefs[Keys.HUB_BASE_URL] = updated.hubBaseUrl.trim().trimEnd('/')
            prefs[Keys.HUB_API_TOKEN] = updated.hubApiToken.trim()
            prefs[Keys.AUTO_SYNC_TO_HUB] = updated.autoSyncToHub
        }
    }
}
