package com.medaumexemplo.downloader.download

/**
 * yt-dlp options, mirroring the desktop engine (src/main/engines/ytdlp.js).
 * youtubedl-android adds --ffmpeg-location and --js-runtimes (QuickJS) itself.
 */
object YtDlpArgs {

    enum class Mode { VIDEO, AUDIO }

    /** One option and its argument, if any. */
    data class Option(val name: String, val value: String? = null)

    const val TAG_TITLE = "BXT"
    const val TAG_PROGRESS = "BXP"
    const val TAG_POSTPROCESS = "BXS"
    const val TAG_FILE = "BXF"

    /** H.264 + AAC in MP4 opens in any editor and player; above 1080p YouTube only has VP9/AV1. */
    fun sortFor(quality: String) = if (quality == "max") "res,acodec:m4a" else "res:$quality,vcodec:h264,acodec:m4a"

    fun build(mode: Mode, dir: String, playlist: Boolean = false, quality: String = "1080"): List<Option> = buildList {
        add(Option("--no-warnings"))
        add(Option("--no-colors"))
        add(Option("--encoding", "utf-8"))
        add(Option("--newline"))
        add(Option("--progress"))
        add(Option("--no-simulate"))
        add(Option("--progress-template",
            "download:$TAG_PROGRESS|%(progress.downloaded_bytes)s|%(progress.total_bytes)s|%(progress.total_bytes_estimate)s|%(progress.speed)s"))
        add(Option("--progress-template", "postprocess:$TAG_POSTPROCESS|%(progress.postprocessor)s|%(progress.status)s"))
        add(Option("--print", "before_dl:$TAG_TITLE|%(format_id)s|%(playlist_index)s|%(n_entries)s|%(id)s|%(title)s"))
        add(Option("--print", "after_move:$TAG_FILE|%(filepath)s"))
        add(Option("--no-mtime"))
        add(Option("-N", "4"))
        add(Option("-P", dir))
        if (playlist) {
            add(Option("--yes-playlist"))
            add(Option("--ignore-errors"))
            add(Option("-o", "%(playlist_title).80B/%(playlist_index)03d - %(title).100B.%(ext)s"))
        } else {
            add(Option("--no-playlist"))
            add(Option("-o", "%(title).100B [%(id)s].%(ext)s"))
        }
        when (mode) {
            Mode.AUDIO -> {
                add(Option("-f", "bestaudio/best"))
                add(Option("-x"))
                add(Option("--audio-format", "mp3"))
                add(Option("--audio-quality", "0"))
            }
            Mode.VIDEO -> {
                add(Option("-S", sortFor(quality)))
                add(Option("--merge-output-format", "mp4"))
            }
        }
    }

    /** Only reads metadata (title, language, available subtitles). */
    fun info(): List<Option> = listOf(
        Option("--no-warnings"), Option("--no-colors"), Option("--encoding", "utf-8"),
        Option("--skip-download"), Option("--no-playlist"), Option("-J"),
    )
}
