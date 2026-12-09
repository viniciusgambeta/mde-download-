package com.medaumexemplo.downloader.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File

/**
 * Copies finished files into Download/Me dá um Download through MediaStore,
 * which needs no storage permission (the app requires Android 10+).
 */
object MediaStoreSaver {

    const val FOLDER = "Me dá um Download"

    data class Saved(val uri: Uri, val name: String, val size: Long, val mime: String)

    fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "srt" -> "application/x-subrip"
            "txt" -> "text/plain"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    /** [subfolder] is relative to the app folder (e.g. a playlist name), or empty. */
    fun save(context: Context, file: File, subfolder: String = ""): Saved {
        val mime = mimeOf(file.name)
        val relative = listOf(Environment.DIRECTORY_DOWNLOADS, FOLDER, subfolder).filter { it.isNotEmpty() }.joinToString("/")
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, relative)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore refused ${file.name}")
        try {
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        // MediaStore may rename on collision ("name (1).mp4").
        val name = resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: file.name
        return Saved(uri, name, file.length(), mime)
    }
}
