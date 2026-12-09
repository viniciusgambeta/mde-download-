package com.medaumexemplo.downloader.detect

/**
 * What the Android app offers for a detected link. v1 has no Instagram login,
 * no Whisper and no Cobalt, so actions that depend on them are dropped, and
 * transcription is offered only where the video's own subtitles can be read
 * (YouTube).
 */
object Suggestion {

    fun supportedActions(match: Detection.Match): List<Action> = match.actions
        .filter { !it.needsInstagramLogin }
        .filter { it.id != ActionId.TRANSCRIPT || match.platform == "youtube" }
        .filter { it.id != ActionId.THUMB || match.platform == "youtube" }
        .mapIndexed { i, a -> a.copy(primary = i == 0) }

    /** At most [max] actions for a notification; Thumbnail is the first to give up its slot. */
    fun notificationActions(match: Detection.Match, max: Int = 3): List<Action> {
        val all = supportedActions(match)
        if (all.size <= max) return all
        return all.filter { it.id != ActionId.THUMB }.take(max)
    }

    /** Same media, same key: a YouTube link copied with or without "&pp=…" or "?si=…" is one suggestion. */
    fun dedupeKey(match: Detection.Match): String =
        if (match.id != null) "${match.platform}:${match.kind}:${match.id}" else match.url

    /** Text detection result to the match worth suggesting, or null when there is nothing to offer. */
    fun suggestible(text: String?): Detection.Match? {
        val match = LinkDetector.detect(text) as? Detection.Match ?: return null
        return match.takeIf { supportedActions(it).isNotEmpty() }
    }

    private val FEMININE = setOf("Música", "Playlist")
    private val PLURAL = setOf("Fotos", "Stories")

    /** "Reel do Instagram copiado", "Música do YouTube Music copiada", "Fotos do TikTok copiadas". */
    fun copiedTitle(match: Detection.Match): String {
        val adjective = when (match.kindLabel) {
            in PLURAL -> "copiadas"
            in FEMININE -> "copiada"
            else -> "copiado"
        }
        val prefix = if (match.platform == "generic") "de" else "do"
        return "${match.kindLabel} $prefix ${match.site} $adjective"
    }

    /** The URL without scheme or "www.", for one-line display. */
    fun shortUrl(url: String): String = url
        .replace(Regex("""^https?://(www\.)?""", RegexOption.IGNORE_CASE), "")
        .trimEnd('/')
}
