package com.medaumexemplo.downloader.suggest

/**
 * Remembers which links were suggested recently, so copying the same link
 * twice in a few minutes does not produce a second notification.
 */
class RecentLinks(private val windowMs: Long = DEFAULT_WINDOW_MS, private val now: () -> Long = System::currentTimeMillis) {

    private val seen = LinkedHashMap<String, Long>()

    /** True (and remembers [url]) when it was not suggested within the window. */
    @Synchronized
    fun claim(url: String): Boolean {
        val t = now()
        seen.entries.removeAll { t - it.value >= windowMs }
        val key = normalize(url)
        if (key in seen) return false
        seen[key] = t
        return true
    }

    private fun normalize(url: String) = url.trim().trimEnd('/').lowercase()

    companion object {
        const val DEFAULT_WINDOW_MS = 5 * 60 * 1000L
    }
}
