package com.medaumexemplo.downloader.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

object Notifications {
    /** Heads-up suggestion after a link is copied. */
    const val CHANNEL_SUGGESTIONS = "suggestions"
    /** Ongoing download progress. */
    const val CHANNEL_PROGRESS = "progress"
    /** Finished or failed downloads. */
    const val CHANNEL_RESULTS = "results"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_SUGGESTIONS, "Links copiados", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Sugere o download quando você copia um link."
                },
                NotificationChannel(CHANNEL_PROGRESS, "Downloads em andamento", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_RESULTS, "Downloads concluídos", NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }
}
