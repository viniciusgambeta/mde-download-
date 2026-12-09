package com.medaumexemplo.downloader.download

import com.medaumexemplo.downloader.detect.Detection
import com.medaumexemplo.downloader.net.Http
import org.json.JSONObject
import java.net.URLEncoder

/** Title and thumbnail shown before downloading. Only YouTube has a cheap public source (oEmbed). */
object Preview {

    data class Info(val title: String?, val author: String?, val thumbUrl: String?)

    fun youtubeThumb(id: String, size: String = "mqdefault") = "https://i.ytimg.com/vi/$id/$size.jpg"

    /** Blocking; call from Dispatchers.IO. Never throws. */
    fun fetch(match: Detection.Match): Info {
        if (match.platform != "youtube" || match.kind == "playlist" || match.id == null) return Info(null, null, null)
        val thumb = youtubeThumb(match.id)
        return try {
            val data = JSONObject(Http.text("https://www.youtube.com/oembed?format=json&url=" + URLEncoder.encode(match.url, "UTF-8")))
            Info(data.optString("title").ifEmpty { null }, data.optString("author_name").ifEmpty { null }, thumb)
        } catch (e: Exception) {
            Info(null, null, thumb)
        }
    }
}
