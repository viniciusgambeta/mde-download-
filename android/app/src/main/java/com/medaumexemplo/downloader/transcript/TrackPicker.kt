package com.medaumexemplo.downloader.transcript

import org.json.JSONObject

/**
 * Picks the subtitle closest to what was spoken (port of pickTrack in
 * src/main/engines/transcript.js): hand-written in the video's language first,
 * then the automatic one of the original language; translations last.
 */
object TrackPicker {

    data class Format(val ext: String, val url: String)
    data class Track(val lang: String, val url: String, val ext: String, val auto: Boolean)

    private val FORMATS = listOf("json3", "vtt", "srt")

    /** Reads `subtitles` / `automatic_captions` (in their original key order) from yt-dlp's -J output. */
    fun fromInfo(info: JSONObject): Track? = pick(
        language = info.optString("language", ""),
        manual = entries(info.optJSONObject("subtitles")).filter { it.first != "live_chat" },
        auto = entries(info.optJSONObject("automatic_captions")),
    )

    private fun entries(obj: JSONObject?): List<Pair<String, List<Format>>> {
        if (obj == null) return emptyList()
        return obj.keys().asSequence().map { lang ->
            val list = obj.optJSONArray(lang)
            lang to (0 until (list?.length() ?: 0)).mapNotNull { i ->
                val f = list!!.optJSONObject(i) ?: return@mapNotNull null
                val url = f.optString("url", "")
                if (url.isEmpty()) null else Format(f.optString("ext", ""), url)
            }
        }.toList()
    }

    fun pick(language: String?, manual: List<Pair<String, List<Format>>>, auto: List<Pair<String, List<Format>>>): Track? {
        val base = (language ?: "").split('-')[0].lowercase()
        val originals = auto.filter { it.first.endsWith("-orig") }
        fun starting(list: List<Pair<String, List<Format>>>, prefix: String) =
            if (prefix.isEmpty()) null else list.firstOrNull { it.first.lowercase().startsWith(prefix) }

        val candidates = listOf(
            starting(manual, base) to false,
            starting(originals, base) to true,
            (if (originals.size == 1) originals[0] else null) to true,
            starting(auto, base) to true,
            starting(manual, "pt") to false,
            starting(manual, "en") to false,
            (starting(originals, "pt") ?: starting(originals, "en")) to true,
            (starting(auto, "pt") ?: starting(auto, "en")) to true,
            manual.firstOrNull() to false,
            auto.firstOrNull() to true,
        )
        for ((entry, isAuto) in candidates) {
            if (entry == null) continue
            val (lang, formats) = entry
            for (ext in FORMATS) {
                val format = formats.firstOrNull { it.ext == ext } ?: continue
                return Track(lang.removeSuffix("-orig"), format.url, ext, isAuto)
            }
        }
        return null
    }
}
