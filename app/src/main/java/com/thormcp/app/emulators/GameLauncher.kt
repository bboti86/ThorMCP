package com.thormcp.app.emulators

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.thormcp.app.data.db.GameEntity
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

class GameLauncher(
    private val context: Context,
    private val emulatorDetector: EmulatorDetector,
    private val settingsRepository: SettingsRepository,
) {
    suspend fun launchGame(
        game: GameEntity,
        emulatorPackageOverride: String? = null,
    ): LaunchResult {
        val romFile = File(game.romPath)
        if (!romFile.exists() || !romFile.isFile) {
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
                ?: snapshot.installedEmulators.firstOrNull { it.category == "retroarch" }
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

        if (targetEmulator.category == "retroarch") {
            val raResult = tryLaunchRetroArch(pkg, targetEmulator.displayName, game, settings.savesRootPath)
            if (raResult.launched) return raResult
        }

        val contentUri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", romFile)
        }.getOrElse { Uri.fromFile(romFile) }

        val mimeType = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(romFile.extension.lowercase())
            ?: "application/octet-stream"

        // Try emulator-specific VIEW/extras first, then generic ACTION_VIEW, then launcher activity
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setPackage(pkg)
            setDataAndType(contentUri, mimeType)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            when {
                pkg.contains("aethersx2") || pkg.contains("nethersx2") || pkg.contains("armsx2") -> {
                    putExtra("bootPath", game.romPath)
                }
                pkg.contains("dolphin") -> {
                    putExtra("AutoStartFile", game.romPath)
                }
            }
        }

        if (canResolve(viewIntent)) {
            val started = runCatching { context.startActivity(viewIntent) }.isSuccess
            if (started) {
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

        val fallbackLaunch = context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("ROM", game.romPath)
            putExtra("bootPath", game.romPath)
        }
        if (fallbackLaunch != null && runCatching { context.startActivity(fallbackLaunch) }.isSuccess) {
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

    private suspend fun tryLaunchRetroArch(
        packageName: String,
        displayName: String,
        game: GameEntity,
        savesRootPath: String,
    ): LaunchResult {
        val detectedCore = emulatorDetector.findBestRetroArchCore(game.platform)
        val corePath = when {
            detectedCore != null && detectedCore.path.endsWith(".so") -> detectedCore.path
            else -> {
                val coreSo = EmulatorCatalog.preferredCoreSoForPlatform(game.platform)
                if (coreSo != null) "/data/data/$packageName/cores/$coreSo" else null
            }
        }

        val intent = Intent(Intent.ACTION_MAIN).apply {
            component = ComponentName(
                packageName,
                "com.retroarch.browser.retroactivity.RetroActivityFuture",
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("ROM", game.romPath)
            if (corePath != null) {
                putExtra("LIBRETRO", corePath)
            }
            val cfgFile = File(savesRootPath, "retroarch.cfg")
            if (cfgFile.exists() && cfgFile.isFile) {
                putExtra("CONFIGFILE", cfgFile.absolutePath)
            }
            putExtra("QUITFOCUS", "")
        }

        return if (canResolve(intent) && runCatching { context.startActivity(intent) }.isSuccess) {
            LaunchResult(
                launched = true,
                emulatorPackage = packageName,
                emulatorName = displayName,
                gameTitle = game.title,
                romPath = game.romPath,
                launchMethod = "RetroActivityFuture",
                message = "Launched '${game.title}' via $displayName" +
                    (corePath?.let { " (core: ${File(it).name})" } ?: "") + ".",
            )
        } else {
            LaunchResult(
                launched = false,
                emulatorPackage = packageName,
                emulatorName = displayName,
                gameTitle = game.title,
                romPath = game.romPath,
                launchMethod = "RetroActivityFuture_unavailable",
                message = "RetroActivityFuture intent unavailable.",
            )
        }
    }

    private fun canResolve(intent: Intent): Boolean =
        context.packageManager.resolveActivity(
            intent,
            PackageManager.ResolveInfoFlags.of(0),
        ) != null
}
