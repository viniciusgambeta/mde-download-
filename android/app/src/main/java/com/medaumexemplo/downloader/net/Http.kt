package com.medaumexemplo.downloader.net

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CancellationException

/** Tiny blocking HTTP helpers; call them from Dispatchers.IO. */
object Http {

    const val USER_AGENT = "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Mobile Safari/537.36"

    class HttpException(val status: Int) : IOException("HTTP $status")

    private fun open(url: String, headers: Map<String, String>): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }

    /**
     * [isActive] lets a coroutine caller stop a transfer: it is checked between
     * reads, and a false answer throws [CancellationException].
     */
    fun text(url: String, headers: Map<String, String> = emptyMap(), isActive: () -> Boolean = { true }): String {
        val conn = open(url, headers)
        try {
            if (conn.responseCode !in 200..299) throw HttpException(conn.responseCode)
            val out = StringBuilder()
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(16 * 1024)
                while (true) {
                    if (!isActive()) throw CancellationException("canceled")
                    val n = reader.read(buf)
                    if (n < 0) break
                    out.append(buf, 0, n)
                }
            }
            return out.toString()
        } finally {
            conn.disconnect()
        }
    }

    fun download(url: String, target: File, isActive: () -> Boolean = { true }, onProgress: (Float?) -> Unit = {}) {
        val conn = open(url, emptyMap())
        try {
            if (conn.responseCode !in 200..299) throw HttpException(conn.responseCode)
            val total = conn.contentLengthLong
            var done = 0L
            conn.inputStream.use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (!isActive()) throw CancellationException("canceled")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress(if (total > 0) done.toFloat() / total else null)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    fun bitmap(url: String): Bitmap? = try {
        val conn = open(url, emptyMap())
        try {
            if (conn.responseCode !in 200..299) null else conn.inputStream.use { BitmapFactory.decodeStream(it) }
        } finally {
            conn.disconnect()
        }
    } catch (e: IOException) {
        null
    }
}
