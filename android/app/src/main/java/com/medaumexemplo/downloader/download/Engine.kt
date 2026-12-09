package com.medaumexemplo.downloader.download

import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The bundled Python + yt-dlp + ffmpeg (youtubedl-android). Unpacking them
 * takes a few seconds on first run, so it happens once, off the main thread.
 */
object Engine {

    private const val TAG = "MDD.Engine"
    private const val PREFS = "engine"
    private const val KEY_LAST_UPDATE = "last_update"
    private const val UPDATE_EVERY_MS = 24 * 60 * 60 * 1000L

    private val lock = Mutex()
    @Volatile private var initialized = false

    suspend fun ready(context: Context) {
        if (initialized) return
        lock.withLock {
            if (initialized) return
            withContext(Dispatchers.IO) {
                val started = System.currentTimeMillis()
                YoutubeDL.getInstance().init(context.applicationContext)
                FFmpeg.getInstance().init(context.applicationContext)
                Log.i(TAG, "engine ready in ${System.currentTimeMillis() - started}ms, yt-dlp ${YoutubeDL.getInstance().version(context)}")
            }
            initialized = true
        }
    }

    /**
     * Sites change all the time and yt-dlp ships fixes often, so it updates
     * itself in the background at most once a day, like the desktop app.
     */
    suspend fun updateInBackground(context: Context) = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_UPDATE, 0)
        if (System.currentTimeMillis() - last < UPDATE_EVERY_MS) return@withContext
        try {
            ready(context)
            val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext, YoutubeDL.UpdateChannel.STABLE)
            prefs.edit().putLong(KEY_LAST_UPDATE, System.currentTimeMillis()).apply()
            Log.i(TAG, "yt-dlp update: $status, now ${YoutubeDL.getInstance().version(context)}")
        } catch (e: Exception) {
            // No internet right now; try again on the next start.
            Log.w(TAG, "yt-dlp update failed", e)
        }
    }
}
