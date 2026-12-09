package com.medaumexemplo.downloader.download

import java.util.Locale

/**
 * Turns the tagged lines printed by yt-dlp (see [YtDlpArgs]) into progress,
 * title and file events. Same arithmetic as the desktop engine.
 */
class YtDlpProgress {

    sealed interface Update {
        /** [fraction] is null when the total size is unknown. */
        data class Progress(val fraction: Float?, val detail: String) : Update
        data class Title(val title: String) : Update
        data class File(val path: String) : Update
    }

    var title: String? = null
        private set
    var mediaId: String? = null
        private set
    val files = mutableListOf<String>()

    // Video and audio usually come as two files merged at the end; the video is
    // almost all the size, so it takes 90% of the bar.
    private var streams = 1
    private var streamIndex = 0
    private var lastFraction = 0f
    private var item = 1
    private var itemCount = 1

    fun onLine(line: String): Update? {
        val parts = line.trim().split('|')
        val rest = parts.drop(1)
        return when (parts[0]) {
            YtDlpArgs.TAG_TITLE -> {
                if (rest.size < 5) return null
                val (formatId, index, count, id) = rest
                mediaId = id
                title = rest.drop(4).joinToString("|")
                streams = if (formatId.contains('+')) 2 else 1
                streamIndex = 0
                lastFraction = 0f
                item = num(index).toInt().takeIf { it > 0 } ?: 1
                itemCount = num(count).toInt().takeIf { it > 0 } ?: 1
                Update.Title(title!!)
            }
            YtDlpArgs.TAG_PROGRESS -> {
                val downloaded = num(rest.getOrNull(0))
                val total = num(rest.getOrNull(1)).takeIf { it > 0 } ?: num(rest.getOrNull(2))
                val fraction = if (total > 0) (downloaded / total).coerceAtMost(1.0).toFloat() else 0f
                if (streams > 1 && streamIndex == 0 && lastFraction > 0.9f && fraction < 0.5f) streamIndex = 1
                lastFraction = fraction
                val detail = buildList {
                    if (itemCount > 1) add("$item de $itemCount")
                    formatSpeed(num(rest.getOrNull(3))).takeIf { it.isNotEmpty() }?.let(::add)
                }.joinToString(" · ")
                Update.Progress(if (total > 0) overall(fraction) else null, detail)
            }
            YtDlpArgs.TAG_POSTPROCESS -> if (rest.getOrNull(1) == "started") Update.Progress(overall(1f), "Finalizando") else null
            YtDlpArgs.TAG_FILE -> {
                val path = rest.joinToString("|")
                files += path
                Update.File(path)
            }
            else -> null
        }
    }

    private fun overall(fraction: Float): Float {
        val within = if (streams > 1) (if (streamIndex == 0) fraction * 0.9f else 0.9f + fraction * 0.1f) else fraction
        return (item - 1 + within) / itemCount
    }

    private fun num(v: String?): Double = if (v.isNullOrEmpty() || v == "NA") 0.0 else v.toDoubleOrNull() ?: 0.0

    companion object {
        fun formatSpeed(bytesPerSec: Double): String {
            if (bytesPerSec <= 0) return ""
            val mb = bytesPerSec / 1048576
            return if (mb >= 1) String.format(Locale.US, "%.1f", mb).replace('.', ',') + " MB/s"
            else "${Math.round(bytesPerSec / 1024)} KB/s"
        }
    }
}
