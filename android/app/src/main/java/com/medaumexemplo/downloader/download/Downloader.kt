package com.medaumexemplo.downloader.download

import android.content.Context
import android.util.Log
import com.medaumexemplo.downloader.detect.ActionId
import com.medaumexemplo.downloader.detect.Detection
import com.medaumexemplo.downloader.detect.LinkDetector
import com.medaumexemplo.downloader.net.Http
import com.medaumexemplo.downloader.transcript.Subtitles
import com.medaumexemplo.downloader.transcript.TrackPicker
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import org.json.JSONObject
import java.io.File

/** Runs one request into a private work folder; the caller moves the files to Downloads. */
class Downloader(private val context: Context) {

    class Failure(message: String, val detail: String? = null) : Exception(message)

    data class Result(val files: List<File>, val title: String?, val workDir: File)

    interface Listener {
        fun progress(fraction: Float?, detail: String)
        fun title(title: String)
    }

    suspend fun run(request: DownloadRequest, processId: String, workDir: File, listener: Listener): Result {
        workDir.mkdirs()
        Engine.ready(context)
        return when (request.action) {
            ActionId.THUMB -> thumbnail(request, workDir, listener)
            ActionId.TRANSCRIPT -> transcript(request, processId, workDir, listener)
            ActionId.AUDIO -> ytDlp(request, YtDlpArgs.Mode.AUDIO, playlist = false, processId, workDir, listener)
            ActionId.PLAYLIST -> ytDlp(request, YtDlpArgs.Mode.VIDEO, playlist = true, processId, workDir, listener)
            ActionId.PLAYLIST_AUDIO -> ytDlp(request, YtDlpArgs.Mode.AUDIO, playlist = true, processId, workDir, listener)
            else -> ytDlp(request, YtDlpArgs.Mode.VIDEO, playlist = false, processId, workDir, listener)
        }
    }

    private fun ytDlp(
        request: DownloadRequest, mode: YtDlpArgs.Mode, playlist: Boolean, processId: String, workDir: File, listener: Listener,
    ): Result {
        val req = YoutubeDLRequest(request.url)
        YtDlpArgs.build(mode, workDir.absolutePath, playlist).forEach { opt ->
            if (opt.value == null) req.addOption(opt.name) else req.addOption(opt.name, opt.value)
        }
        val progress = YtDlpProgress()
        try {
            YoutubeDL.getInstance().execute(req, processId) { _, _, line ->
                when (val u = progress.onLine(line)) {
                    is YtDlpProgress.Update.Progress -> listener.progress(u.fraction, u.detail)
                    is YtDlpProgress.Update.Title -> listener.title(u.title)
                    else -> Unit
                }
            }
        } catch (e: YoutubeDL.CanceledException) {
            throw e
        } catch (e: YoutubeDLException) {
            // One unavailable item (in a playlist) does not spoil those that worked.
            if (progress.files.isEmpty()) {
                val stderr = e.message.orEmpty()
                Log.w(TAG, "yt-dlp failed: ${stderr.takeLast(1500)}")
                throw Failure(ErrorMessages.friendly(stderr), stderr.takeLast(1500))
            }
        }
        val files = progress.files.map(::File).filter { it.exists() }
        if (files.isEmpty()) throw Failure("O yt-dlp não conseguiu baixar esse link.")
        return Result(files, progress.title, workDir)
    }

    /** Tries largest to smallest: not every video has the 1280x720 version. */
    private suspend fun thumbnail(request: DownloadRequest, workDir: File, listener: Listener): Result {
        val match = LinkDetector.detect(request.url) as? Detection.Match
        val id = match?.id ?: throw Failure("Não encontrei a thumbnail desse vídeo.")
        val info = Preview.fetch(match)
        info.title?.let(listener::title)
        val name = safeName(if (info.title != null) "${info.title} [$id] thumbnail" else "youtube_${id}_thumbnail") + ".jpg"
        val job = currentCoroutineContext()
        for (size in listOf("maxresdefault", "sddefault", "hqdefault")) {
            job.ensureActive()
            val file = File(workDir, name)
            try {
                Http.download(Preview.youtubeThumb(id, size), file, isActive = { job.isActive }) { listener.progress(it, "") }
                return Result(listOf(file), info.title, workDir)
            } catch (e: Exception) {
                file.delete()
            }
        }
        job.ensureActive()
        throw Failure("Não encontrei a thumbnail desse vídeo.")
    }

    /** Transcript from the subtitle the platform already has (instant, no video download). */
    private suspend fun transcript(request: DownloadRequest, processId: String, workDir: File, listener: Listener): Result {
        listener.progress(null, "Procurando legenda")
        val req = YoutubeDLRequest(request.url)
        YtDlpArgs.info().forEach { opt -> if (opt.value == null) req.addOption(opt.name) else req.addOption(opt.name, opt.value) }
        val json = try {
            YoutubeDL.getInstance().execute(req, processId).out
        } catch (e: YoutubeDL.CanceledException) {
            throw e
        } catch (e: YoutubeDLException) {
            throw Failure(ErrorMessages.friendly(e.message.orEmpty()), e.message)
        }
        val info = JSONObject(json)
        val title = info.optString("title").ifEmpty { null }
        val id = info.optString("id").ifEmpty { "youtube" }
        title?.let(listener::title)

        val track = TrackPicker.fromInfo(info) ?: throw Failure("Esse vídeo não tem legenda pronta.")
        val job = currentCoroutineContext()
        job.ensureActive()
        listener.progress(null, "Baixando legenda")
        val body = try {
            Http.text(track.url, isActive = { job.isActive })
        } catch (e: Http.HttpException) {
            throw Failure(if (e.status == 429) "Muitas requisições seguidas. Tenta de novo em instantes." else "Não consegui baixar a legenda (erro ${e.status}).")
        }
        val cues = Subtitles.parse(body, track.ext)
        if (cues.isEmpty()) throw Failure("A legenda veio vazia.")

        val base = safeName("${title ?: "youtube"} [$id] transcrição")
        val source = "${if (track.auto) "legenda automática" else "legenda"} do YouTube (${track.lang})"
        val txt = File(workDir, "$base.txt").apply {
            writeText(Subtitles.textDocument(cues, title, info.optString("webpage_url").ifEmpty { request.url }, source))
        }
        val srt = File(workDir, "$base.srt").apply { writeText(Subtitles.toSrt(cues)) }
        return Result(listOf(txt, srt), title, workDir)
    }

    companion object {
        private const val TAG = "MDD.Download"

        /**
         * File-system safe name of at most [maxBytes] UTF-8 bytes. File names are
         * limited to 255 bytes, not characters, so a CJK title must be cut by bytes;
         * the default leaves room for an extension and a " (1)" collision suffix.
         */
        fun safeName(name: String, maxBytes: Int = 200): String = truncateUtf8(
            name
                .replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim(),
            maxBytes,
        ).trim().ifEmpty { "download" }

        /** Longest prefix of [text] within [maxBytes] UTF-8 bytes, never splitting a code point. */
        internal fun truncateUtf8(text: String, maxBytes: Int): String {
            var bytes = 0
            var end = 0
            while (end < text.length) {
                val codePoint = text.codePointAt(end)
                val size = when {
                    codePoint < 0x80 -> 1
                    codePoint < 0x800 -> 2
                    codePoint < 0x10000 -> 3
                    else -> 4
                }
                if (bytes + size > maxBytes) break
                bytes += size
                end += Character.charCount(codePoint)
            }
            return text.substring(0, end)
        }
    }
}
