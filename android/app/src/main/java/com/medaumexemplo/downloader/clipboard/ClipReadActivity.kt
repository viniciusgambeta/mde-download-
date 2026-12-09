package com.medaumexemplo.downloader.clipboard

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log

/**
 * Fallback clipboard reader: an invisible, untouchable activity that reads the
 * clip once it gains window focus and finishes immediately.
 */
class ClipReadActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overrideTransitionCompat()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val text = try {
            val clip = getSystemService(ClipboardManager::class.java).primaryClip
            if (clip == null || clip.itemCount == 0) null else clip.getItemAt(0).coerceToText(this)?.toString()
        } catch (e: SecurityException) {
            Log.w(TAG, "clipboard read denied", e)
            null
        }
        callback?.invoke(text)
        callback = null
        finish()
        overrideTransitionCompat()
    }

    @Suppress("DEPRECATION")
    private fun overrideTransitionCompat() = overridePendingTransition(0, 0)

    companion object {
        private const val TAG = "MDD.Clip"
        private var callback: ((String?) -> Unit)? = null

        fun launch(context: Context, onResult: (String?) -> Unit) {
            callback = onResult
            context.startActivity(
                Intent(context, ClipReadActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or Intent.FLAG_ACTIVITY_NO_HISTORY,
                ),
            )
        }
    }
}
