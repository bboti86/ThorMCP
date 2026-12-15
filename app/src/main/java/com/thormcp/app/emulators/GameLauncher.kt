package com.thormcp.app.emulators

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.thormcp.app.R
import com.thormcp.app.data.db.GameEntity
import com.thormcp.app.data.prefs.SettingsProvider
import com.thormcp.app.data.prefs.SettingsRepository
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
data class LaunchResult(
    val launched: Boolean,
    val emulatorPackage: String?,
    val emulatorName: String?,
    val gameTitle: String,
    val romPath: String,
    val launchMethod: String,
    val message: String,
)

data class RetroArchLaunchSpec(
    val romPath: String,
    val corePath: String?,
    val configFilePath: String,
)

interface LaunchPlatformBridge {
    fun canStartActivityDirectly(): Boolean
    fun canResolveRetroArch(packageName: String): Boolean
    fun startRetroArch(packageName: String, spec: RetroArchLaunchSpec): Boolean
    fun postRetroArchNotification(
        game: GameEntity,
        emulatorName: String,
        packageName: String,
        spec: RetroArchLaunchSpec,
    ): Boolean

    fun canResolveView(packageName: String, romFile: File): Boolean
    fun startView(packageName: String, romFile: File): Boolean
    fun postViewNotification(
        game: GameEntity,
        emulatorName: String,
        packageName: String,
        romFile: File,
    ): Boolean

    fun canResolveMain(packageName: String): Boolean
    fun startMain(packageName: String, romPath: String): Boolean
    fun postMainNotification(
        game: GameEntity,
        emulatorName: String,
        packageName: String,
        romPath: String,
    ): Boolean
}

class AndroidLaunchPlatformBridge(
    private val context: Context,
    private val isAppInForeground: () -> Boolean,
) : LaunchPlatformBridge {

    override fun canStartActivityDirectly(): Boolean =
        isAppInForeground() || Settings.canDrawOverlays(context)

    override fun canResolveRetroArch(packageName: String): Boolean =
        canResolve(buildRetroArchIntent(packageName, RetroArchLaunchSpec("", null, "")))

    override fun startRetroArch(packageName: String, spec: RetroArchLaunchSpec): Boolean =
        runCatching { context.startActivity(buildRetroArchIntent(packageName, spec)) }.isSuccess

    override fun postRetroArchNotification(
        game: GameEntity,
        emulatorName: String,
        packageName: String,
        spec: RetroArchLaunchSpec,
    ): Boolean = postLaunchNotification(
        game = game,
        emulatorName = emulatorName,
        launchIntent = buildRetroArchIntent(packageName, spec),
    )

    override fun canResolveView(packageName: String, romFile: File): Boolean =
        canResolve(buildViewIntent(packageName, romFile))

    override fun startView(packageName: String, romFile: File): Boolean =
        runCatching { context.startActivity(buildViewIntent(packageName, romFile)) }.isSuccess

    override fun postViewNotification(
        game: GameEntity,
        emulatorName: String,
        packageName: String,
        romFile: File,
    ): Boolean = postLaunchNotification(
        game = game,
        emulatorName = emulatorName,
        launchIntent = buildViewIntent(packageName, romFile),
    )

    override fun canResolveMain(packageName: String): Boolean =
        buildMainIntent(packageName, "") != null

    override fun startMain(packageName: String, romPath: String): Boolean {
        val intent = buildMainIntent(packageName, romPath) ?: return false
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    override fun postMainNotification(
        game: GameEntity,
        emulatorName: String,
        packageName: String,
        romPath: String,
    ): Boolean {
        val intent = buildMainIntent(packageName, romPath) ?: return false
        return postLaunchNotification(game = game, emulatorName = emulatorName, launchIntent = intent)
    }

    private fun buildRetroArchIntent(packageName: String, spec: RetroArchLaunchSpec): Intent =
        Intent(Intent.ACTION_MAIN).apply {
            component = ComponentName(
                packageName,
                "com.retroarch.browser.retroactivity.RetroActivityFuture",
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("ROM", spec.romPath)
            if (!spec.corePath.isNullOrBlank()) {
                putExtra("LIBRETRO", spec.corePath)
            }
            if (spec.configFilePath.isNotBlank()) {
                putExtra("CONFIGFILE", spec.configFilePath)
            }
            putExtra("QUITFOCUS", "")
        }

    private fun buildViewIntent(packageName: String, romFile: File): Intent {
        val contentUri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", romFile)
        }.getOrElse { Uri.fromFile(romFile) }

        val mimeType = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(romFile.extension.lowercase())
            ?: "application/octet-stream"

        return Intent(Intent.ACTION_VIEW).apply {
            setPackage(packageName)
            setDataAndType(contentUri, mimeType)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
            when {
                packageName.contains("aethersx2") ||
                    packageName.contains("nethersx2") ||
                    packageName.contains("armsx2") -> {
                    putExtra("bootPath", romFile.absolutePath)
                }
                packageName.contains("dolphin") -> {
                    putExtra("AutoStartFile", romFile.absolutePath)
                }
            }
        }
    }

    private fun buildMainIntent(packageName: String, romPath: String): Intent? =
        context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (romPath.isNotBlank()) {
                putExtra("ROM", romPath)
                putExtra("bootPath", romPath)
            }
        }

    private fun canResolve(intent: Intent): Boolean =
        context.packageManager.resolveActivity(
            intent,
            PackageManager.ResolveInfoFlags.of(0),
        ) != null

    private fun postLaunchNotification(
        game: GameEntity,
        emulatorName: String,
        launchIntent: Intent,
    ): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        if (!nm.areNotificationsEnabled()) return false

        val channel = NotificationChannel(
            LAUNCH_CHANNEL_ID,
            context.getString(R.string.launch_notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.launch_notification_channel_desc)
        }
        nm.createNotificationChannel(channel)

        val requestCode = ((game.id.toInt() and 0x0FFF) + 18765)
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification = NotificationCompat.Builder(context, LAUNCH_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_thormcp)
            .setColor(0xFF38BDF8.toInt())
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentTitle("Tap to launch ${game.title}")
            .setContentText("Open in $emulatorName (${game.platform.uppercase()})")
            .setContentIntent(pendingIntent)
            .build()

        return runCatching {
            nm.notify(requestCode, notification)
        }.isSuccess
    }

    companion object {
        const val LAUNCH_CHANNEL_ID = "thormcp_launch_channel"
    }
}

internal fun resolveRetroArchCorePath(
    packageName: String,
    platform: String,
    detectedCore: DetectedRetroArchCore?,
): String? {
    if (detectedCore != null) {
        val rawPath = detectedCore.path.trim()
        if (rawPath.endsWith(".so", ignoreCase = true)) {
            return rawPath
        }
        val fileName = detectedCore.fileName.trim()
        if (fileName.endsWith(".so", ignoreCase = true)) {
            return "/data/data/$packageName/cores/$fileName"
        }
    }
    val preferred = EmulatorCatalog.preferredCoreSoForPlatform(platform) ?: return null
    return "/data/data/$packageName/cores/$preferred"
}

internal fun resolveRetroArchConfigPath(
    savesRootPath: String,
    packageName: String,
    defaultRetroArchDir: String = EmulatorDetector.DEFAULT_RETROARCH_ROOT,
): String {
    val trimmedSaves = savesRootPath.trim()
    val candidates = buildList {
        if (trimmedSaves.isNotEmpty()) {
            val savesDir = File(trimmedSaves)
            add(File(savesDir, "retroarch.cfg"))
            savesDir.parentFile?.let { parent ->
                add(File(parent, "retroarch.cfg"))
            }
        }
        val trimmedDefault = defaultRetroArchDir.trim()
        if (trimmedDefault.isNotEmpty()) {
            add(File(trimmedDefault, "retroarch.cfg"))
        }
    }
    return candidates.firstOrNull { it.exists() && it.isFile }?.absolutePath
        ?: "/storage/emulated/0/Android/data/$packageName/files/retroarch.cfg"
}

class GameLauncher(
    private val emulatorDetector: EmulatorLookup,
    private val settingsRepository: SettingsProvider,
    private val bridge: LaunchPlatformBridge,
    private val defaultRetroArchDir: String = EmulatorDetector.DEFAULT_RETROARCH_ROOT,
) {
    constructor(
        context: Context,
        emulatorDetector: EmulatorDetector,
        settingsRepository: SettingsRepository,
        isAppInForeground: () -> Boolean = { false },
    ) : this(
        emulatorDetector = emulatorDetector,
        settingsRepository = settingsRepository,
        bridge = AndroidLaunchPlatformBridge(context, isAppInForeground),
    )

    suspend fun launchGame(
        game: GameEntity,
        emulatorPackageOverride: String? = null,
    ): LaunchResult {
        val romFile = File(game.romPath)
        if (!romFile.exists() || (!romFile.isFile && game.platform !in setOf("ps3", "vita", "wiiu", "openmw"))) {
            return LaunchResult(
                launched = false,
                emulatorPackage = emulatorPackageOverride,
                emulatorName = null,
                gameTitle = game.title,
                romPath = game.romPath,
                launchMethod = "none",
                message = "ROM file not found on device: ${game.romPath}",
            )
        }

        val compatible = emulatorDetector.findCompatibleEmulators(game.platform)
        val snapshot = emulatorDetector.getSnapshot()
        val targetEmulator = if (!emulatorPackageOverride.isNullOrBlank()) {
            snapshot.installedEmulators.firstOrNull { it.packageName == emulatorPackageOverride }
                ?: return LaunchResult(
                    launched = false,
                    emulatorPackage = emulatorPackageOverride,
                    emulatorName = null,
                    gameTitle = game.title,
                    romPath = game.romPath,
                    launchMethod = "none",
                    message = "Requested emulator package '$emulatorPackageOverride' is not installed on this device.",
                )
        } else {
            compatible.firstOrNull()
                ?: return LaunchResult(
                    launched = false,
                    emulatorPackage = null,
                    emulatorName = null,
                    gameTitle = game.title,
                    romPath = game.romPath,
                    launchMethod = "none",
                    message = "No compatible installed emulator detected for platform '${game.platform}'.",
                )
        }

        val pkg = targetEmulator.packageName
        val settings = settingsRepository.getCurrentSettings()

        if (targetEmulator.category == "retroarch" && bridge.canResolveRetroArch(pkg)) {
            val detectedCore = emulatorDetector.findBestRetroArchCore(game.platform)
            val corePath = resolveRetroArchCorePath(pkg, game.platform, detectedCore)
            val configPath = resolveRetroArchConfigPath(settings.savesRootPath, pkg, defaultRetroArchDir)
            val spec = RetroArchLaunchSpec(
                romPath = game.romPath,
                corePath = corePath,
                configFilePath = configPath,
            )

            if (!bridge.canStartActivityDirectly()) {
                val posted = bridge.postRetroArchNotification(game, targetEmulator.displayName, pkg, spec)
                return LaunchResult(
                    launched = false,
                    emulatorPackage = pkg,
                    emulatorName = targetEmulator.displayName,
                    gameTitle = game.title,
                    romPath = game.romPath,
                    launchMethod = "notification_prompt",
                    message = buildBalBlockedMessage(game.title, targetEmulator.displayName, posted),
                )
            }

            if (bridge.startRetroArch(pkg, spec)) {
                return LaunchResult(
                    launched = true,
                    emulatorPackage = pkg,
                    emulatorName = targetEmulator.displayName,
                    gameTitle = game.title,
                    romPath = game.romPath,
                    launchMethod = "RetroActivityFuture",
                    message = "Launched '${game.title}' via ${targetEmulator.displayName}" +
                        (corePath?.let { " (core: ${File(it).name})" } ?: "") + ".",
                )
            }
        }

        if (romFile.isFile && bridge.canResolveView(pkg, romFile)) {
            if (!bridge.canStartActivityDirectly()) {
                val posted = bridge.postViewNotification(game, targetEmulator.displayName, pkg, romFile)
                return LaunchResult(
                    launched = false,
                    emulatorPackage = pkg,
                    emulatorName = targetEmulator.displayName,
                    gameTitle = game.title,
                    romPath = game.romPath,
                    launchMethod = "notification_prompt",
                    message = buildBalBlockedMessage(game.title, targetEmulator.displayName, posted),
                )
            }

            if (bridge.startView(pkg, romFile)) {
                return LaunchResult(
                    launched = true,
                    emulatorPackage = pkg,
                    emulatorName = targetEmulator.displayName,
                    gameTitle = game.title,
                    romPath = game.romPath,
                    launchMethod = "ACTION_VIEW",
                    message = "Launched '${game.title}' in ${targetEmulator.displayName}.",
                )
            }
        }

        if (bridge.canResolveMain(pkg)) {
            if (!bridge.canStartActivityDirectly()) {
                val posted = bridge.postMainNotification(game, targetEmulator.displayName, pkg, game.romPath)
                return LaunchResult(
                    launched = false,
                    emulatorPackage = pkg,
                    emulatorName = targetEmulator.displayName,
                    gameTitle = game.title,
                    romPath = game.romPath,
                    launchMethod = "notification_prompt",
                    message = buildBalBlockedMessage(game.title, targetEmulator.displayName, posted),
                )
            }

            if (bridge.startMain(pkg, game.romPath)) {
                return LaunchResult(
                    launched = true,
                    emulatorPackage = pkg,
                    emulatorName = targetEmulator.displayName,
                    gameTitle = game.title,
                    romPath = game.romPath,
                    launchMethod = "ACTION_MAIN_FALLBACK",
                    message = "Opened ${targetEmulator.displayName} (package did not accept direct ACTION_VIEW for '${romFile.name}').",
                )
            }
        }

        return LaunchResult(
            launched = false,
            emulatorPackage = pkg,
            emulatorName = targetEmulator.displayName,
            gameTitle = game.title,
            romPath = game.romPath,
            launchMethod = "failed",
            message = "Unable to start '${targetEmulator.displayName}' ($pkg) with ROM '${game.romPath}'.",
        )
    }

    private fun buildBalBlockedMessage(
        gameTitle: String,
        emulatorName: String,
        notificationPosted: Boolean,
    ): String = if (notificationPosted) {
        "Android blocked background launch of '$emulatorName' because ThorMCP is in the background without 'Display over other apps' permission. Posted a 'Tap to launch $gameTitle' notification on the device; grant Overlay permission in ThorMCP Settings or Dashboard for instant background launches."
    } else {
        "Android blocked background launch of '$emulatorName' because ThorMCP lacks 'Display over other apps' permission, and device notifications are disabled. Grant Overlay permission (or bring ThorMCP to the foreground) to launch '$gameTitle'."
    }
}
