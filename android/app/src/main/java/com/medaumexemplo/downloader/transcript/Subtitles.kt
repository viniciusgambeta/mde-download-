package com.medaumexemplo.downloader.transcript

import org.json.JSONObject

/**
 * Reads subtitles in several formats and renders the transcript as a .txt of
 * running paragraphs and a timed .srt (port of src/main/engines/subtitles.js).
 */
object Subtitles {

    data class Cue(val start: Long, var end: Long, val text: String)

    private val ENTITIES = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "#39" to "'")
    private val ENTITY = Regex("&(amp|lt|gt|quot|apos|nbsp|#39);")
    private val TAG = Regex("<[^>]+>")
    private val SPACES = Regex("""\s+""")
    private val TIME = Regex("""(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{1,3})\s*-->\s*(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{1,3})""")
    private val SENTENCE_END = Regex("""[.!?…]["')]?$""")

    fun clean(text: String): String = text
        .replace(TAG, "")
        .replace(ENTITY) { ENTITIES.getValue(it.groupValues[1]) }
        .replace(SPACES, " ")
        .trim()

    /** A cue must not stay on screen after the next one starts (YouTube's automatic ones overlap on purpose). */
    private fun fixOverlaps(cues: MutableList<Cue>): List<Cue> {
        for (i in 0 until cues.size - 1) {
            if (cues[i].end > cues[i + 1].start) cues[i].end = cues[i + 1].start
        }
        return cues.filter { it.text.isNotEmpty() && it.end > it.start }
    }

    /** YouTube's "json3" format. */
    fun parseJson3(source: String): List<Cue> {
        val events = JSONObject(source).optJSONArray("events") ?: return emptyList()
        val cues = mutableListOf<Cue>()
        for (i in 0 until events.length()) {
            val event = events.optJSONObject(i) ?: continue
            // "aAppend" events only mark a line break on screen.
            val segs = event.optJSONArray("segs") ?: continue
            if (event.has("aAppend")) continue
            val raw = buildString { for (j in 0 until segs.length()) append(segs.optJSONObject(j)?.optString("utf8", "") ?: "") }
            val text = clean(raw)
            if (text.isEmpty()) continue
            val start = event.optLong("tStartMs", 0)
            cues += Cue(start, start + event.optLong("dDurationMs", 2000), text)
        }
        return fixOverlaps(cues)
    }

    private fun toMs(h: String, m: String, s: String, ms: String) =
        (((h.ifEmpty { "0" }.toLong() * 60) + m.toLong()) * 60 + s.toLong()) * 1000 + ms.padEnd(3, '0').toLong()

    /** WebVTT and SRT (both are blocks with "-->"). */
    fun parseTimed(source: String): List<Cue> {
        val cues = mutableListOf<Cue>()
        for (block in source.replace("\r", "").split(Regex("""\n{2,}"""))) {
            val lines = block.split('\n')
            val at = lines.indexOfFirst { TIME.containsMatchIn(it) }
            if (at < 0) continue
            val g = TIME.find(lines[at])!!.groupValues
            val text = clean(lines.drop(at + 1).joinToString(" "))
            if (text.isEmpty()) continue
            val end = toMs(g[5], g[6], g[7], g[8])
            // Rolling captions repeat the previous line; keep only what is new.
            val previous = cues.lastOrNull()
            if (previous != null && previous.text == text) {
                previous.end = end
                continue
            }
            cues += Cue(toMs(g[1], g[2], g[3], g[4]), end, text)
        }
        return fixOverlaps(cues)
    }

    fun parse(source: String, format: String) = if (format == "json3") parseJson3(source) else parseTimed(source)

    fun stamp(ms: Long): String =
        String.format(java.util.Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3_600_000, (ms / 60_000) % 60, (ms / 1000) % 60, ms % 1000)

    fun toSrt(cues: List<Cue>): String =
        cues.mapIndexed { i, cue -> "${i + 1}\n${stamp(cue.start)} --> ${stamp(cue.end)}\n${cue.text}\n" }.joinToString("\n")

    /** Joins speech into paragraphs: break on a long pause, or when the paragraph is big and the sentence ended. */
    fun toText(cues: List<Cue>): String {
        val paragraphs = mutableListOf<String>()
        var current = ""
        var lastEnd = 0L
        for (cue in cues) {
            val pause = cue.start - lastEnd
            val longEnough = current.length > 450 && SENTENCE_END.containsMatchIn(current)
            if (current.isNotEmpty() && (pause > 2500 || longEnough || current.length > 900)) {
                paragraphs += current
                current = ""
            }
            current = if (current.isNotEmpty()) "$current ${cue.text}" else cue.text
            lastEnd = cue.end
        }
        if (current.isNotEmpty()) paragraphs += current
        return paragraphs.joinToString("\n\n")
    }

    /** The .txt body: a header (title, url, source) and the paragraphs. */
    fun textDocument(cues: List<Cue>, title: String?, url: String?, source: String?): String {
        val header = listOfNotNull(title, url, source?.let { "Fonte: $it" }).joinToString("\n")
        return "$header\n\n${toText(cues)}\n"
    }
}
