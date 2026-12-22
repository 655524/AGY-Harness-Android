package com.gmh.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.gmh.app.core.runtime.AgentRuntimeService
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GmhApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        installCrashLogger()
        createRuntimeNotificationChannel()
    }

    private fun installCrashLogger() {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val report = "[$ts] Thread=${thread.name}\n$sw"
                val outDir = getExternalFilesDir(null) ?: filesDir
                File(outDir, "last_crash.txt").writeText(report)
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun createRuntimeNotificationChannel() {
        val channel = NotificationChannel(
            AgentRuntimeService.NOTIFICATION_CHANNEL_ID,
            getString(R.string.fgs_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.fgs_channel_desc)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }
}
