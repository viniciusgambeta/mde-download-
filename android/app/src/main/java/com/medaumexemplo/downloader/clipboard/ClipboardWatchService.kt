package com.medaumexemplo.downloader.clipboard

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.medaumexemplo.downloader.App
import com.medaumexemplo.downloader.BuildConfig
import com.medaumexemplo.downloader.detect.Suggestion
import com.medaumexemplo.downloader.download.Preview
import com.medaumexemplo.downloader.net.Http
import com.medaumexemplo.downloader.notify.SuggestionNotifier
import com.medaumexemplo.downloader.suggest.RecentLinks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Notices when the user copies something in another app, reads the clipboard
 * for an instant through an invisible focused overlay, and suggests the
 * download when it is a supported link.
 *
 * It only receives clicks, toasts, announcements and window-state events
 * (see res/xml/clipboard_watch_service.xml) and never reads window content.
 */
class ClipboardWatchService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private lateinit var reader: OverlayClipboardReader
    private val recent = RecentLinks()
    private val readClipboard = Runnable { readAndSuggest() }
    private var probeReceiver: BroadcastReceiver? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        reader = OverlayClipboardReader(this)
        running = true
        if (BuildConfig.DEBUG) registerProbe()
        Log.i(TAG, "service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val signal = CopySignal.Event(
            kind = when (event.eventType) {
                AccessibilityEvent.TYPE_VIEW_CLICKED -> CopySignal.Kind.CLICK
                AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> CopySignal.Kind.TOAST
                AccessibilityEvent.TYPE_ANNOUNCEMENT -> CopySignal.Kind.ANNOUNCEMENT
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> CopySignal.Kind.WINDOW_STATE
                else -> CopySignal.Kind.OTHER
            },
            packageName = event.packageName?.toString(),
            className = event.className?.toString(),
            texts = event.text.mapNotNull { it?.toString() },
            description = event.contentDescription?.toString(),
        )
        if (!CopySignal.isCopy(signal, packageName)) return
        val delay = SystemClock.uptimeMillis() - event.eventTime
        Log.i(TAG, "copy signal ${signal.kind} from ${signal.packageName} (delivered ${delay}ms after the event)")
        // A copy often produces a click and a toast; read once, after the clip is surely set.
        main.removeCallbacks(readClipboard)
        main.postDelayed(readClipboard, READ_DELAY_MS)
    }

    private fun readAndSuggest() {
        reader.read { text ->
            if (text != null) onClip(text, "overlay")
            else {
                Log.w(TAG, "overlay read failed; trying the invisible activity")
                ClipReadActivity.launch(this) { fallback -> fallback?.let { onClip(it, "activity") } }
            }
        }
    }

    private fun onClip(text: String, via: String) {
        val match = Suggestion.suggestible(text)
        if (match == null) {
            Log.i(TAG, "clip read via $via is not a supported link (${text.length} chars)")
            return
        }
        if (!recent.claim(Suggestion.dedupeKey(match))) {
            Log.i(TAG, "link already suggested recently: ${match.platform}/${match.kind}")
            return
        }
        Log.i(TAG, "suggesting ${match.platform}/${match.kind}" + if (BuildConfig.DEBUG) " ${match.url}" else "")
        SuggestionNotifier.show(this, match)
        // Title and thumbnail arrive later; the notification is updated in place.
        (application as App).scope.launch(Dispatchers.IO) {
            val info = Preview.fetch(match)
            if (info.title == null && info.thumbUrl == null) return@launch
            val thumb = info.thumbUrl?.let(Http::bitmap)
            SuggestionNotifier.show(this@ClipboardWatchService, match, info.title, thumb)
        }
    }

    /** Debug builds only: `adb shell am broadcast -a <pkg>.PROBE_READ -p <pkg>` reads the clipboard on demand. */
    private fun registerProbe() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val started = SystemClock.elapsedRealtime()
                reader.read { text -> Log.i(TAG, "probe read -> ${text?.let { "\"${it.take(120)}\"" }} in ${SystemClock.elapsedRealtime() - started}ms") }
            }
        }
        ContextCompat.registerReceiver(this, receiver, IntentFilter(ACTION_PROBE_READ), ContextCompat.RECEIVER_EXPORTED)
        probeReceiver = receiver
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        running = false
        main.removeCallbacks(readClipboard)
        probeReceiver?.let { runCatching { unregisterReceiver(it) } }
        Log.i(TAG, "service destroyed")
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MDD.Watch"
        private const val READ_DELAY_MS = 300L
        const val ACTION_PROBE_READ = "com.medaumexemplo.downloader.PROBE_READ"

        /** True while the system has the service bound (this process only). */
        @Volatile var running = false
            private set
    }
}
