package com.medaumexemplo.downloader.detect

/**
 * Port of the desktop detector (src/main/detect.js): given pasted text, finds the
 * network, the kind of content and the actions that make sense, from the URL
 * pattern alone, without touching the network.
 */

enum class ActionId { VIDEO, AUDIO, THUMB, TRANSCRIPT, MEDIA, STORY, STORIES, HIGHLIGHT, AVATAR, PLAYLIST, PLAYLIST_AUDIO }

data class Action(
    val id: ActionId,
    val label: String,
    /** Needs a logged-in Instagram session (desktop only for now). */
    val needsInstagramLogin: Boolean = false,
    /** The first action is the primary one (the one Enter triggers on desktop). */
    val primary: Boolean = false,
)

object Actions {
    val VIDEO = Action(ActionId.VIDEO, "Vídeo")
    val AUDIO = Action(ActionId.AUDIO, "Áudio")
    val THUMB = Action(ActionId.THUMB, "Thumbnail")
    val TRANSCRIPT = Action(ActionId.TRANSCRIPT, "Transcrição")
    val MEDIA = Action(ActionId.MEDIA, "Baixar")
    val STORY = Action(ActionId.STORY, "Este story", needsInstagramLogin = true)
    val STORIES = Action(ActionId.STORIES, "Stories", needsInstagramLogin = true)
    val ALL_STORIES = Action(ActionId.STORIES, "Todos os stories", needsInstagramLogin = true)
    val HIGHLIGHT = Action(ActionId.HIGHLIGHT, "Baixar destaque", needsInstagramLogin = true)
    val AVATAR = Action(ActionId.AVATAR, "Foto de perfil", needsInstagramLogin = true)
    val PLAYLIST = Action(ActionId.PLAYLIST, "Playlist inteira")
    val PLAYLIST_AUDIO = Action(ActionId.PLAYLIST_AUDIO, "Só áudio")
}

sealed interface Detection {
    data class Match(
        val url: String,
        val platform: String,
        val site: String,
        val kind: String,
        val kindLabel: String,
        val actions: List<Action>,
        val id: String? = null,
        val username: String? = null,
        /** The engine can pick a resolution (yt-dlp). */
        val quality: Boolean = false,
        /** Desktop downloads this through Cobalt. */
        val cobalt: Boolean = false,
        /** Short link whose real kind is only known when downloading. */
        val shortLink: Boolean = false,
    ) : Detection

    /** [reason] is null when the text is not a link at all. */
    data class NoMatch(val reason: String?) : Detection
}

/** Minimal URL view with the same parts the desktop code reads from WHATWG URL. */
class ParsedUrl(val href: String, val hostname: String, val pathname: String, private val query: String) {
    fun param(name: String): String? = query.split('&').firstNotNullOfOrNull { pair ->
        val key = pair.substringBefore('=')
        if (decode(key) == name) decode(pair.substringAfter('=', "")) else null
    }

    private fun decode(s: String) = runCatching { java.net.URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    override fun toString() = href

    companion object {
        private val HOST = Regex("""^[\p{L}\p{N}.-]+$""")

        fun parse(raw: String): ParsedUrl? {
            val scheme = Regex("""^(https?)://""", RegexOption.IGNORE_CASE).find(raw) ?: return null
            val rest = raw.substring(scheme.range.last + 1)
            val authorityEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
            val authority = rest.substring(0, authorityEnd).substringAfterLast('@')
            val host = authority.substringBefore(':').lowercase()
            if (host.isEmpty() || !HOST.matches(host) || host.startsWith('.') || host.endsWith('.')) return null
            val port = authority.substringAfter(':', "")
            if (port.isNotEmpty() && !port.all(Char::isDigit)) return null
            val tail = rest.substring(authorityEnd).substringBefore('#')
            val path = tail.substringBefore('?').ifEmpty { "/" }
            val query = tail.substringAfter('?', "")
            val href = "${scheme.groupValues[1].lowercase()}://${authority.lowercase()}$path" +
                (if (query.isNotEmpty()) "?$query" else "")
            return ParsedUrl(href, host, path, query)
        }
    }
}

object LinkDetector {

    /** Instagram pages that are not usernames. */
    private val IG_RESERVED = setOf(
        "p", "reel", "reels", "tv", "stories", "explore", "accounts", "direct", "share",
        "about", "developer", "legal", "web", "api", "challenge", "emails", "graphql",
        "oauth", "privacy", "press", "session", "your_activity", "ads", "help",
    )

    /** Sites Cobalt understands on desktop (besides Instagram, TikTok and X, handled apart). */
    private val COBALT_SITES = listOf(
        Triple("facebook", "Facebook", Regex("""(^|\.)(facebook\.com|fb\.watch)$""")),
        Triple("reddit", "Reddit", Regex("""(^|\.)(reddit\.com|redd\.it)$""")),
        Triple("pinterest", "Pinterest", Regex("""(^|\.)(pinterest\.[a-z.]+|pin\.it)$""")),
        Triple("vimeo", "Vimeo", Regex("""(^|\.)vimeo\.com$""")),
        Triple("twitch", "Twitch", Regex("""(^|\.)twitch\.tv$""")),
        Triple("soundcloud", "SoundCloud", Regex("""(^|\.)soundcloud\.com$""")),
        Triple("bluesky", "Bluesky", Regex("""(^|\.)bsky\.app$""")),
        Triple("snapchat", "Snapchat", Regex("""(^|\.)snapchat\.com$""")),
        Triple("dailymotion", "Dailymotion", Regex("""(^|\.)(dailymotion\.com|dai\.ly)$""")),
        Triple("loom", "Loom", Regex("""(^|\.)loom\.com$""")),
        Triple("streamable", "Streamable", Regex("""(^|\.)streamable\.com$""")),
        Triple("tumblr", "Tumblr", Regex("""(^|\.)tumblr\.com$""")),
        Triple("bilibili", "Bilibili", Regex("""(^|\.)(bilibili\.com|b23\.tv)$""")),
    )

    private val URL_IN_TEXT = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val BARE_LINK = Regex("""^[\w-]+(\.[\w-]+)+/\S*$""")
    private val TRAILING_PUNCTUATION = Regex("""[),.;!?]+$""")
    private val YOUTUBE_ID = Regex("""^[\w-]{11}$""")
    private val IG_USERNAME = Regex("""^@?[\w.]{1,30}$""")

    fun extractUrl(text: String?): ParsedUrl? {
        if (text.isNullOrBlank()) return null
        val trimmed = text.trim()
        var raw = URL_IN_TEXT.find(trimmed)?.value
        // Link pasted without "https://" (e.g. instagram.com/p/abc).
        if (raw == null && BARE_LINK.matches(trimmed)) raw = "https://$trimmed"
        if (raw == null) return null
        return ParsedUrl.parse(raw.replace(TRAILING_PUNCTUATION, ""))
    }

    fun detect(text: String?): Detection {
        val url = extractUrl(text) ?: return Detection.NoMatch(null)
        val host = url.hostname.replace(Regex("""^(www|m|mobile)\."""), "")

        if (Regex("""(^|\.)(youtube\.com|youtube-nocookie\.com)$""").containsMatchIn(host) || host == "youtu.be") {
            return youtube(url, host)
        }
        if (Regex("""(^|\.)(instagram\.com|instagr\.am)$""").containsMatchIn(host)) return instagram(url)
        if (Regex("""(^|\.)tiktok\.com$""").containsMatchIn(host)) return tiktok(url)
        if (Regex("""^(twitter\.com|x\.com|vxtwitter\.com|fixvx\.com|fxtwitter\.com)$""").matches(host)) return twitter(url)

        for ((platform, site, re) in COBALT_SITES) {
            if (re.containsMatchIn(host)) {
                val actions = if (platform == "soundcloud") listOf(Actions.AUDIO) else listOf(Actions.MEDIA, Actions.AUDIO)
                return match(url, platform, site, "media", "Link", actions, cobalt = true)
            }
        }

        // Any other site: yt-dlp knows more than a thousand.
        return match(url, "generic", host, "media", "Link", listOf(Actions.VIDEO, Actions.AUDIO), quality = true)
    }

    private fun parts(url: ParsedUrl) = url.pathname.split('/').filter { it.isNotEmpty() }

    private fun match(
        url: ParsedUrl, platform: String, site: String, kind: String, kindLabel: String, actions: List<Action>,
        id: String? = null, username: String? = null, quality: Boolean = false, cobalt: Boolean = false,
        shortLink: Boolean = false,
    ) = Detection.Match(
        url = url.href, platform = platform, site = site, kind = kind, kindLabel = kindLabel,
        actions = actions.mapIndexed { i, a -> a.copy(primary = i == 0) },
        id = id, username = username, quality = quality, cobalt = cobalt, shortLink = shortLink,
    )

    private fun youtube(url: ParsedUrl, host: String): Detection {
        val parts = parts(url)
        val music = host.startsWith("music.")
        var id: String? = null
        var kind = "video"

        when {
            host == "youtu.be" -> id = parts.getOrNull(0)
            parts.getOrNull(0) == "watch" -> id = url.param("v")
            parts.getOrNull(0) == "shorts" -> { id = parts.getOrNull(1); kind = "short" }
            parts.getOrNull(0) in setOf("live", "embed", "v") -> id = parts.getOrNull(1)
        }

        if (id != null && YOUTUBE_ID.matches(id)) {
            val actions = if (music) listOf(Actions.AUDIO, Actions.VIDEO, Actions.THUMB)
            else listOf(Actions.VIDEO, Actions.AUDIO, Actions.THUMB, Actions.TRANSCRIPT)
            val label = if (kind == "short") "Short" else if (music) "Música" else "Vídeo"
            return match(url, "youtube", if (music) "YouTube Music" else "YouTube", kind, label, actions, id = id, quality = true)
        }

        val list = url.param("list")
        if (parts.getOrNull(0) == "playlist" && !list.isNullOrEmpty()) {
            return match(url, "youtube", "YouTube", "playlist", "Playlist", listOf(Actions.PLAYLIST, Actions.PLAYLIST_AUDIO), id = list, quality = true)
        }

        return Detection.NoMatch("Cole o link de um vídeo, short ou playlist.")
    }

    private fun instagram(url: ParsedUrl): Detection {
        var parts = parts(url)
        fun clean(u: String) = u.removePrefix("@").lowercase()

        if (parts.getOrNull(0) == "share") {
            return match(url, "instagram", "Instagram", "share", "Link", listOf(Actions.MEDIA), id = parts.last())
        }

        if (parts.getOrNull(0) == "stories") {
            if (parts.getOrNull(1) == "highlights" && parts.getOrNull(2) != null) {
                return match(url, "instagram", "Instagram", "highlight", "Destaque", listOf(Actions.HIGHLIGHT), id = parts[2])
            }
            if (parts.getOrNull(1) != null && parts.getOrNull(2) != null) {
                return match(url, "instagram", "Instagram", "story", "Story", listOf(Actions.STORY, Actions.ALL_STORIES),
                    id = parts[2], username = clean(parts[1]))
            }
            if (parts.getOrNull(1) != null) {
                return match(url, "instagram", "Instagram", "stories", "Stories", listOf(Actions.STORIES), username = clean(parts[1]))
            }
        }

        // instagram.com/user/reel/ID form.
        if (parts.size >= 3 && parts[1] in setOf("p", "reel", "reels", "tv")) parts = parts.drop(1)

        if (parts.getOrNull(0) in setOf("reel", "reels", "tv") && parts.getOrNull(1) != null) {
            return match(url, "instagram", "Instagram", "reel", "Reel", listOf(Actions.VIDEO, Actions.AUDIO, Actions.TRANSCRIPT), id = parts[1])
        }
        if (parts.getOrNull(0) == "p" && parts.getOrNull(1) != null) {
            return match(url, "instagram", "Instagram", "post", "Post", listOf(Actions.MEDIA), id = parts[1])
        }
        if (parts.size == 1 && parts[0].lowercase() !in IG_RESERVED && IG_USERNAME.matches(parts[0])) {
            return match(url, "instagram", "Instagram", "profile", "Perfil", listOf(Actions.AVATAR, Actions.STORIES), username = clean(parts[0]))
        }

        return Detection.NoMatch("Cole o link de um post, reel, story ou perfil.")
    }

    private fun tiktok(url: ParsedUrl): Detection {
        val parts = parts(url)
        val idx = parts.indexOfFirst { it == "video" || it == "photo" }
        if (idx >= 0 && parts.getOrNull(idx + 1) != null) {
            val photo = parts[idx] == "photo"
            val actions = if (photo) listOf(Actions.MEDIA, Actions.AUDIO) else listOf(Actions.VIDEO, Actions.AUDIO, Actions.TRANSCRIPT)
            return match(url, "tiktok", "TikTok", if (photo) "photo" else "video", if (photo) "Fotos" else "Vídeo", actions,
                id = parts[idx + 1].replace(Regex("""\D.*$"""), ""))
        }
        // Short link (vm.tiktok.com/xxx, tiktok.com/t/xxx): the kind is only known when downloading.
        if (parts.isNotEmpty() && !parts[0].startsWith("@")) {
            return match(url, "tiktok", "TikTok", "video", "Vídeo", listOf(Actions.MEDIA, Actions.AUDIO, Actions.TRANSCRIPT),
                id = parts.last(), shortLink = true)
        }
        return Detection.NoMatch("Cole o link de um vídeo do TikTok.")
    }

    private fun twitter(url: ParsedUrl): Detection {
        val parts = parts(url)
        val idx = parts.indexOf("status")
        val id = if (idx >= 0) parts.getOrNull(idx + 1) else null
        if (id != null && id.all(Char::isDigit) && id.isNotEmpty()) {
            return match(url, "x", "X", "post", "Post", listOf(Actions.MEDIA, Actions.AUDIO), id = id)
        }
        return Detection.NoMatch("Cole o link de um post do X.")
    }
}
