package com.medaumexemplo.downloader.download

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.text.format.Formatter
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.medaumexemplo.downloader.R
import com.medaumexemplo.downloader.notify.Notifications
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runs downloads in the foreground, one at a time, with a progress
 * notification (and Cancel) per job, then a "saved" notification with
 * Abrir / Compartilhar.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Mutex()
    private val jobs = ConcurrentHashMap<Int, Job>()
    private val manager by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    /** The progress notification of the running job; it is also the foreground notification. */
    @Volatile private var current: Notification? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val request = if (intent?.action == ACTION_START) DownloadRequest.readFrom(intent) else null
        // startForegroundService() must be answered promptly, whatever the intent.
        goForeground(current ?: progressNotification(0, request, request?.title, null, "Preparando"))
        when (intent?.action) {
            ACTION_CANCEL -> cancel(intent.getIntExtra(EXTRA_JOB_ID, 0))
            ACTION_START -> request?.let(::enqueue)
        }
        if (jobs.isEmpty()) stopSelfSafely()
        return START_NOT_STICKY
    }

    private fun goForeground(notification: Notification) = ServiceCompat.startForeground(
        this, PROGRESS_ID, notification,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
    )

    private fun enqueue(request: DownloadRequest) {
        val jobId = nextId.incrementAndGet()
        if (request.suggestionId != 0) manager.cancel(request.suggestionId)
        val job = scope.launch {
            queue.withLock { runJob(jobId, request) }
        }
        jobs[jobId] = job
        job.invokeOnCompletion {
            jobs.remove(jobId)
            if (jobs.isEmpty()) stopSelfSafely()
        }
    }

    private fun showProgress(notification: Notification) {
        current = notification
        manager.notify(PROGRESS_ID, notification)
    }

    private suspend fun runJob(jobId: Int, request: DownloadRequest) {
        val processId = "job-$jobId"
        val workDir = File(cacheDir, "downloads/$jobId")
        var title = request.title
        val setTitle = { t: String -> if (t.isNotBlank()) title = t }
        var lastPost = 0L
        val listener = object : Downloader.Listener {
            override fun progress(fraction: Float?, detail: String) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastPost < 500 && fraction != 1f) return
                lastPost = now
                showProgress(progressNotification(jobId, request, title, fraction, detail))
            }

            override fun title(title: String) = setTitle(title)
        }
        showProgress(progressNotification(jobId, request, title, null, "Preparando"))
        Log.i(TAG, "job $jobId start ${request.action} ${request.url}")
        try {
            // yt-dlp runs blocking on this IO thread; Cancel kills its process by id.
            val result = Downloader(this@DownloadService).run(request, processId, workDir, listener)
            val subfolder = if (request.action.name.startsWith("PLAYLIST")) Downloader.safeName(result.title ?: "Playlist", maxBytes = 120) else ""
            // Cancel may land while a blocking step finishes; never publish a cancelled job.
            val job = currentCoroutineContext()
            val saved = result.files.map {
                job.ensureActive()
                MediaStoreSaver.save(this, it, playlistFolder(it, workDir, subfolder))
            }
            Log.i(TAG, "job $jobId saved ${saved.map { "${it.name} (${it.size} bytes) -> ${it.uri}" }}")
            manager.notify(jobId, doneNotification(request, saved))
        } catch (e: CancellationException) {
            Log.i(TAG, "job $jobId canceled")
            throw e
        } catch (e: YoutubeDL.CanceledException) {
            Log.i(TAG, "job $jobId canceled")
        } catch (e: Downloader.Failure) {
            Log.w(TAG, "job $jobId failed: ${e.message}")
            manager.notify(jobId, failedNotification(request, title, e.message ?: ""))
        } catch (e: Exception) {
            Log.e(TAG, "job $jobId crashed", e)
            manager.notify(jobId, failedNotification(request, title, "Algo deu errado: ${e.message ?: e.javaClass.simpleName}"))
        } finally {
            workDir.deleteRecursively()
        }
    }

    /** Playlist items keep their playlist folder (yt-dlp writes "<playlist>/<n> - title.ext"). */
    private fun playlistFolder(file: File, workDir: File, fallback: String): String {
        val parent = file.parentFile ?: return fallback
        return if (parent.absolutePath != workDir.absolutePath && fallback.isNotEmpty()) parent.name else fallback
    }

    private fun cancel(jobId: Int) {
        YoutubeDL.getInstance().destroyProcessById("job-$jobId")
        jobs[jobId]?.cancel()
    }

    private fun stopSelfSafely() {
        current = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // ---------- notifications ----------

    private fun progressNotification(jobId: Int, request: DownloadRequest?, title: String?, fraction: Float?, detail: String): Notification {
        val text = listOf(title ?: request?.url.orEmpty(), detail).filter { it.isNotBlank() }.joinToString(" · ")
        val builder = NotificationCompat.Builder(this, Notifications.CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(request?.progressTitle ?: "Baixando")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(1000, ((fraction ?: 0f) * 1000).toInt(), fraction == null)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (jobId != 0) {
            val cancel = PendingIntent.getService(
                this, jobId, Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_JOB_ID, jobId),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(0, "Cancelar", cancel)
        }
        return builder.build()
    }

    private fun doneNotification(request: DownloadRequest, saved: List<MediaStoreSaver.Saved>): Notification {
        val first = saved.first()
        val text = if (saved.size == 1) "${first.name} · ${Formatter.formatShortFileSize(this, first.size)}"
        else "${saved.size} arquivos · ${Formatter.formatShortFileSize(this, saved.sumOf { it.size })}"
        val reqCode = nextId.incrementAndGet()
        val open = PendingIntent.getActivity(
            this, reqCode,
            Intent(Intent.ACTION_VIEW).setDataAndType(first.uri, first.mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val sendIntent = if (saved.size == 1) {
            Intent(Intent.ACTION_SEND).setType(first.mime).putExtra(Intent.EXTRA_STREAM, first.uri)
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(saved.map { it.uri }))
        }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val share = PendingIntent.getActivity(
            this, reqCode + 1,
            Intent.createChooser(sendIntent, "Compartilhar").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, Notifications.CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(request.doneTitle)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Abrir", open)
            .addAction(0, "Compartilhar", share)
            .build()
    }

    private fun failedNotification(request: DownloadRequest, title: String?, message: String): Notification =
        NotificationCompat.Builder(this, Notifications.CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("Não deu para baixar")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOfNotNull(message, title ?: request.url).joinToString("\n")))
            .setAutoCancel(true)
            .build()

    companion object {
        private const val TAG = "MDD.Service"
        private const val ACTION_START = "com.medaumexemplo.downloader.START"
        private const val ACTION_CANCEL = "com.medaumexemplo.downloader.CANCEL"
        private const val EXTRA_JOB_ID = "job_id"
        private const val PROGRESS_ID = 1
        private val nextId = AtomicInteger(1000)

        fun startIntent(context: Context, request: DownloadRequest): Intent =
            request.writeTo(Intent(context, DownloadService::class.java).setAction(ACTION_START))

        fun start(context: Context, request: DownloadRequest) =
            ContextCompat.startForegroundService(context, startIntent(context, request))

        /**
         * For notification actions: starts the download without opening any screen.
         * Extras don't count in PendingIntent identity, so the data URI carries the
         * url and action; otherwise FLAG_UPDATE_CURRENT could retarget another
         * notification's button that happens to share the request code.
         */
        fun pendingStart(context: Context, request: DownloadRequest, requestCode: Int): PendingIntent {
            val intent = startIntent(context, request).setData(
                Uri.Builder().scheme("mdd").authority("download")
                    .appendPath(request.action.name)
                    .appendQueryParameter("url", request.url)
                    .build(),
            )
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            return PendingIntent.getForegroundService(context, requestCode, intent, flags)
        }
    }
}
