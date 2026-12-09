package com.medaumexemplo.downloader.clipboard

import android.accessibilityservice.AccessibilityService
import android.content.ClipboardManager
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * Reads the clipboard from an accessibility service.
 *
 * Since Android 10 only the focused app (or the default keyboard) may read the
 * clipboard. An accessibility service can add an overlay window; if that window
 * is focusable it takes input focus for a moment, which makes our app the
 * focused one. We read the clip as soon as focus arrives and remove the window.
 *
 * Measured on HyperOS 3 / Android 16: a window with alpha 0 never gets focus,
 * alpha 0.01 does (in ~100 ms). The view draws nothing, so a 1x1 px window at
 * 1% opacity is invisible.
 */
class OverlayClipboardReader(private val service: AccessibilityService) {

    private val main = Handler(Looper.getMainLooper())
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val clipboard = service.getSystemService(ClipboardManager::class.java)
    private var pending: View? = null

    /** Calls [onResult] on the main thread with the clip text, or null if it could not be read. */
    fun read(onResult: (String?) -> Unit) {
        if (pending != null) {
            Log.w(TAG, "read already in progress; skipping")
            onResult(null)
            return
        }
        var done = false
        lateinit var view: View
        val finish: (String?) -> Unit = { text ->
            if (!done) {
                done = true
                main.removeCallbacksAndMessages(view)
                // Removing the window from inside its own focus callback crashes the view root; post it.
                main.post {
                    runCatching { windowManager.removeViewImmediate(view) }
                    pending = null
                }
                onResult(text)
            }
        }
        view = object : View(service) {
            override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
                super.onWindowFocusChanged(hasWindowFocus)
                if (hasWindowFocus) finish(readClip())
            }
        }
        val params = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Focusable (no FLAG_NOT_FOCUSABLE), but never takes touches or the keyboard.
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = WINDOW_ALPHA
            windowAnimations = 0
        }
        try {
            windowManager.addView(view, params)
            pending = view
        } catch (e: RuntimeException) {
            Log.w(TAG, "could not add overlay", e)
            onResult(null)
            return
        }
        main.postAtTime({
            Log.w(TAG, "overlay never got focus; giving up")
            finish(null)
        }, view, SystemClock.uptimeMillis() + FOCUS_TIMEOUT_MS)
    }

    private fun readClip(): String? = try {
        val clip = clipboard.primaryClip
        if (clip == null || clip.itemCount == 0) null
        else clip.getItemAt(0).coerceToText(service)?.toString()
    } catch (e: SecurityException) {
        Log.w(TAG, "clipboard read denied", e)
        null
    }

    companion object {
        private const val TAG = "MDD.Clip"
        private const val FOCUS_TIMEOUT_MS = 1500L
        private const val WINDOW_ALPHA = 0.01f
    }
}
