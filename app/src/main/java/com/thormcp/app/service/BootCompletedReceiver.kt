package com.thormcp.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.thormcp.app.ThorMcpApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = appContext as? ThorMcpApplication
                val autoStart = app?.container?.settingsRepository?.getCurrentSettings()?.autoStartOnBoot == true
                if (autoStart) {
                    McpForegroundService.start(appContext)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
