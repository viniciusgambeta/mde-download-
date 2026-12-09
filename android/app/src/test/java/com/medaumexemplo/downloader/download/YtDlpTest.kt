package com.medaumexemplo.downloader.download

import com.medaumexemplo.downloader.download.YtDlpArgs.Mode
import com.medaumexemplo.downloader.download.YtDlpArgs.Option
import com.medaumexemplo.downloader.download.YtDlpProgress.Update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpTest {

    // ---------- args ----------

    @Test fun `video prefers h264 aac mp4 at the chosen resolution`() {
        val args = YtDlpArgs.build(Mode.VIDEO, "/tmp/x")
        assertTrue(Option("-S", "res:1080,vcodec:h264,acodec:m4a") in args)
        assertTrue(Option("--merge-output-format", "mp4") in args)
        assertTrue(Option("--no-playlist") in args)
        assertTrue(Option("-o", "%(title).100B [%(id)s].%(ext)s") in args)
        assertTrue(Option("-P", "/tmp/x") in args)
        assertFalse(args.any { it.name == "-x" })
    }

    @Test fun `max quality only sorts by resolution`() {
        assertEquals("res,acodec:m4a", YtDlpArgs.sortFor("max"))
        assertEquals("res:720,vcodec:h264,acodec:m4a", YtDlpArgs.sortFor("720"))
    }

    @Test fun `audio extracts best quality mp3`() {
        val args = YtDlpArgs.build(Mode.AUDIO, "/tmp/x")
        assertTrue(Option("-f", "bestaudio/best") in args)
        assertTrue(Option("-x") in args)
        assertTrue(Option("--audio-format", "mp3") in args)
        assertTrue(Option("--audio-quality", "0") in args)
        assertFalse(args.any { it.name == "-S" })
    }

    @Test fun `playlist goes to its own folder and skips broken items`() {
        val args = YtDlpArgs.build(Mode.AUDIO, "/tmp/x", playlist = true)
        assertTrue(Option("--yes-playlist") in args)
        assertTrue(Option("--ignore-errors") in args)
        assertTrue(Option("-o", "%(playlist_title).80B/%(playlist_index)03d - %(title).100B.%(ext)s") in args)
        assertFalse(Option("--no-playlist") in args)
    }

    @Test fun `tagged output is requested twice for progress and print`() {
        val args = YtDlpArgs.build(Mode.VIDEO, "/tmp/x")
        assertEquals(2, args.count { it.name == "--progress-template" })
        assertEquals(2, args.count { it.name == "--print" })
    }

    // ---------- progress ----------

    @Test fun `single stream progress`() {
        val p = YtDlpProgress()
        assertEquals(Update.Title("Me at the zoo"), p.onLine("BXT|18|NA|NA|jNQXAC9IVRw|Me at the zoo"))
        assertEquals("jNQXAC9IVRw", p.mediaId)
        val u = p.onLine("BXP|500|1000|NA|2097152") as Update.Progress
        assertEquals(0.5f, u.fraction!!, 1e-6f)
        assertEquals("2,0 MB/s", u.detail)
    }

    @Test fun `titles with pipes survive`() {
        val p = YtDlpProgress()
        p.onLine("BXT|18|NA|NA|id|a|b")
        assertEquals("a|b", p.title)
    }

    @Test fun `merged video and audio weight 90 and 10 percent`() {
        val p = YtDlpProgress()
        p.onLine("BXT|137+140|NA|NA|id|t")
        assertEquals(0.45f, (p.onLine("BXP|50|100|NA|NA") as Update.Progress).fraction!!, 1e-6f)
        p.onLine("BXP|95|100|NA|NA")
        // The audio stream starts: progress restarts below half.
        assertEquals(0.92f, (p.onLine("BXP|20|100|NA|NA") as Update.Progress).fraction!!, 1e-6f)
    }

    @Test fun `estimate is used when total is unknown, nothing when both missing`() {
        val p = YtDlpProgress()
        assertEquals(0.25f, (p.onLine("BXP|25|NA|100|NA") as Update.Progress).fraction!!, 1e-6f)
        assertNull((p.onLine("BXP|25|NA|NA|NA") as Update.Progress).fraction)
    }

    @Test fun `playlist items split the bar`() {
        val p = YtDlpProgress()
        p.onLine("BXT|18|2|4|id|t")
        val u = p.onLine("BXP|50|100|NA|1024") as Update.Progress
        assertEquals(0.375f, u.fraction!!, 1e-6f)
        assertEquals("2 de 4 · 1 KB/s", u.detail)
    }

    @Test fun `postprocess and files`() {
        val p = YtDlpProgress()
        assertEquals(Update.Progress(1f, "Finalizando"), p.onLine("BXS|Merger|started"))
        assertNull(p.onLine("BXS|Merger|finished"))
        assertEquals(Update.File("/a/b|c.mp4"), p.onLine("BXF|/a/b|c.mp4"))
        assertEquals(listOf("/a/b|c.mp4"), p.files)
        assertNull(p.onLine("[youtube] Extracting URL"))
        assertNull(p.onLine("BXT|short"))
    }

    // ---------- errors ----------

    @Test fun `known errors get friendly messages`() {
        assertEquals("Conteúdo privado.", ErrorMessages.friendly("WARNING: x\nERROR: [youtube] abc: Private video. Sign in"))
        assertEquals("Esse site ainda não é suportado.", ErrorMessages.friendly("ERROR: Unsupported URL: https://x"))
        assertEquals("Muitas requisições seguidas. Tenta de novo em instantes.", ErrorMessages.friendly("ERROR: HTTP Error 429: Too Many Requests"))
    }

    @Test fun `unknown errors are cleaned`() {
        assertEquals("Something odd happened", ErrorMessages.friendly("ERROR: [generic] abc: Something odd happened; please report this issue"))
        assertEquals("O yt-dlp não conseguiu baixar esse link.", ErrorMessages.friendly("no error line"))
    }

    @Test fun `transient errors`() {
        assertTrue(ErrorMessages.isTransient("ERROR: HTTP Error 503"))
        assertFalse(ErrorMessages.isTransient("ERROR: Private video"))
    }
}
