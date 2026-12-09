package com.medaumexemplo.downloader.transcript

import com.medaumexemplo.downloader.transcript.TrackPicker.Format
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranscriptTest {

    // ---------- parsing ----------

    @Test fun `json3 skips line-break events and cleans text`() {
        val src = """{"events":[
            {"tStartMs":0,"dDurationMs":3000,"segs":[{"utf8":"Olá &amp; "},{"utf8":"<b>bem-vindos</b>"}]},
            {"tStartMs":1000,"aAppend":1,"segs":[{"utf8":"\n"}]},
            {"tStartMs":2000,"dDurationMs":2000,"segs":[{"utf8":"segunda"}]},
            {"tStartMs":5000}
        ]}"""
        val cues = Subtitles.parseJson3(src)
        assertEquals(listOf("Olá & bem-vindos", "segunda"), cues.map { it.text })
        // The first cue is cut where the second starts.
        assertEquals(2000L, cues[0].end)
    }

    @Test fun `vtt with rolling duplicates and short hours`() {
        val src = "WEBVTT\n\n00:00.500 --> 00:02.000\nprimeira\n\n00:02.000 --> 00:04.000\nprimeira\n\n1:00:01.5 --> 1:00:03.25\n<c>última</c>\n"
        val cues = Subtitles.parseTimed(src)
        assertEquals(2, cues.size)
        assertEquals(500L, cues[0].start)
        assertEquals(4000L, cues[0].end)
        assertEquals(3_601_500L, cues[1].start)
        assertEquals(3_603_250L, cues[1].end)
        assertEquals("última", cues[1].text)
    }

    @Test fun `srt with commas and crlf`() {
        val cues = Subtitles.parse("1\r\n00:00:01,000 --> 00:00:02,000\r\nOi\r\n\r\n2\r\n00:00:02,000 --> 00:00:03,000\r\n\r\n", "srt")
        assertEquals(listOf("Oi"), cues.map { it.text })
    }

    @Test fun `srt output`() {
        val srt = Subtitles.toSrt(listOf(Subtitles.Cue(0, 1500, "a"), Subtitles.Cue(3_723_004, 3_724_000, "b")))
        assertEquals("1\n00:00:00,000 --> 00:00:01,500\na\n\n2\n01:02:03,004 --> 01:02:04,000\nb\n", srt)
    }

    @Test fun `paragraphs break on long pauses`() {
        val text = Subtitles.toText(listOf(Subtitles.Cue(0, 1000, "um"), Subtitles.Cue(1200, 2000, "dois"), Subtitles.Cue(6000, 7000, "três")))
        assertEquals("um dois\n\ntrês", text)
    }

    @Test fun `paragraphs break when long and the sentence ended`() {
        val long = "a".repeat(460) + "."
        val text = Subtitles.toText(listOf(Subtitles.Cue(0, 1000, long), Subtitles.Cue(1000, 2000, "seguinte")))
        assertEquals("$long\n\nseguinte", text)
    }

    @Test fun `text document header`() {
        val doc = Subtitles.textDocument(listOf(Subtitles.Cue(0, 1, "oi")), "Título", "https://u", "legenda do YouTube (pt)")
        assertEquals("Título\nhttps://u\nFonte: legenda do YouTube (pt)\n\noi\n", doc)
    }

    // ---------- track picking ----------

    private fun fmts(vararg ext: String) = ext.map { Format(it, "https://sub/$it") }

    @Test fun `manual subtitle in the video language wins`() {
        val t = TrackPicker.pick("pt-BR", listOf("en" to fmts("vtt"), "pt-BR" to fmts("vtt", "json3")), listOf("pt-orig" to fmts("json3")))!!
        assertEquals("pt-BR", t.lang)
        assertEquals("json3", t.ext)
        assertEquals(false, t.auto)
    }

    @Test fun `original automatic caption when there is no manual one`() {
        val t = TrackPicker.pick("en", emptyList(), listOf("de" to fmts("vtt"), "en-orig" to fmts("vtt"), "en" to fmts("vtt")))!!
        assertEquals("en", t.lang)
        assertEquals(true, t.auto)
        assertEquals("https://sub/vtt", t.url)
    }

    @Test fun `unknown language falls back to pt then en`() {
        val t = TrackPicker.pick(null, listOf("fr" to fmts("vtt"), "en" to fmts("srt")), emptyList())!!
        assertEquals("en", t.lang)
        assertEquals("srt", t.ext)
    }

    @Test fun `no usable format means no track`() {
        assertNull(TrackPicker.pick("en", listOf("en" to fmts("ttml")), emptyList()))
        assertNull(TrackPicker.pick("en", emptyList(), emptyList()))
    }

    @Test fun `reads yt-dlp json and ignores live chat`() {
        val info = JSONObject("""{"language":"pt","subtitles":{"live_chat":[{"ext":"json","url":"x"}]},
            "automatic_captions":{"en":[{"ext":"vtt","url":"https://en"}],"pt-orig":[{"ext":"json3","url":"https://pt"},{"ext":"vtt"}]}}""")
        val t = TrackPicker.fromInfo(info)!!
        assertEquals("pt", t.lang)
        assertEquals("https://pt", t.url)
    }
}
