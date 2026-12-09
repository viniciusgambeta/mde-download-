package com.medaumexemplo.downloader.notify

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.medaumexemplo.downloader.R
import com.medaumexemplo.downloader.detect.Detection
import com.medaumexemplo.downloader.detect.Suggestion
import com.medaumexemplo.downloader.download.DownloadRequest
import com.medaumexemplo.downloader.download.DownloadService
import com.medaumexemplo.downloader.ui.SheetActivity

/** The heads-up "Reel do Instagram copiado" notification with up to three download actions. */
object SuggestionNotifier {

    private const val TAG = "MDD.Suggest"
    private const val TIMEOUT_MS = 10 * 60 * 1000L
    private const val MAX_ACTIONS = 3

    fun idFor(url: String) = 0x5000_0000 or (url.hashCode() and 0x0FFF_FFFF)

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Posts (or updates, once the thumbnail/title arrive) the suggestion for [match]. */
    fun show(context: Context, match: Detection.Match, title: String? = null, thumbnail: Bitmap? = null) {
        if (!canNotify(context)) {
            Log.w(TAG, "notifications not allowed; suggestion dropped")
            return
        }
        val id = idFor(match.url)
        val body = PendingIntent.getActivity(
            context, id, SheetActivity.intent(context, match.url),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(context, Notifications.CHANNEL_SUGGESTIONS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(Suggestion.copiedTitle(match))
            .setContentText(title ?: Suggestion.shortUrl(match.url))
            .setSubText(if (title != null) Suggestion.shortUrl(match.url) else null)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(body)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(TIMEOUT_MS)
        thumbnail?.let(builder::setLargeIcon)
        Suggestion.notificationActions(match, MAX_ACTIONS).forEachIndexed { i, action ->
            val request = DownloadRequest(match.url, action.id, title, suggestionId = id)
            builder.addAction(0, action.label, DownloadService.pendingStart(context, request, id + 1 + i))
        }
        context.getSystemService(NotificationManager::class.java).notify(id, builder.build())
    }
}
