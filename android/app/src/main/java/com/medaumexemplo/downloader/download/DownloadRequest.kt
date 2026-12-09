package com.medaumexemplo.downloader.download

import android.content.Intent
import com.medaumexemplo.downloader.detect.ActionId

/** One download the user asked for, carried in intents. */
data class DownloadRequest(
    val url: String,
    val action: ActionId,
    /** Known title, if any (shown until yt-dlp reports the real one). */
    val title: String? = null,
    /** The suggestion notification to dismiss once the download starts. */
    val suggestionId: Int = 0,
) {
    fun writeTo(intent: Intent): Intent = intent
        .putExtra(EXTRA_URL, url)
        .putExtra(EXTRA_ACTION, action.name)
        .putExtra(EXTRA_TITLE, title)
        .putExtra(EXTRA_SUGGESTION_ID, suggestionId)

    /** "Baixando vídeo", "Gerando transcrição". */
    val progressTitle: String
        get() = when (action) {
            ActionId.VIDEO -> "Baixando vídeo"
            ActionId.AUDIO -> "Baixando áudio"
            ActionId.THUMB -> "Baixando thumbnail"
            ActionId.TRANSCRIPT -> "Gerando transcrição"
            ActionId.PLAYLIST -> "Baixando playlist"
            ActionId.PLAYLIST_AUDIO -> "Baixando áudio da playlist"
            else -> "Baixando"
        }

    /** "Vídeo salvo", "Transcrição salva". */
    val doneTitle: String
        get() = when (action) {
            ActionId.VIDEO -> "Vídeo salvo"
            ActionId.AUDIO -> "Áudio salvo"
            ActionId.THUMB -> "Thumbnail salva"
            ActionId.TRANSCRIPT -> "Transcrição salva"
            ActionId.PLAYLIST, ActionId.PLAYLIST_AUDIO -> "Playlist salva"
            else -> "Download salvo"
        }

    companion object {
        private const val EXTRA_URL = "url"
        private const val EXTRA_ACTION = "action"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SUGGESTION_ID = "suggestion_id"

        fun readFrom(intent: Intent): DownloadRequest? {
            val url = intent.getStringExtra(EXTRA_URL) ?: return null
            val action = intent.getStringExtra(EXTRA_ACTION)?.let { runCatching { ActionId.valueOf(it) }.getOrNull() } ?: return null
            return DownloadRequest(url, action, intent.getStringExtra(EXTRA_TITLE), intent.getIntExtra(EXTRA_SUGGESTION_ID, 0))
        }
    }
}
