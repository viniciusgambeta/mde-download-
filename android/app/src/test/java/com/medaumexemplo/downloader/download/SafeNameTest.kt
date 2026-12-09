package com.medaumexemplo.downloader.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeNameTest {

    private fun utf8(s: String) = s.toByteArray(Charsets.UTF_8).size

    @Test fun `long CJK title fits the byte budget with room for the extension`() {
        val title = "日本語のタイトル".repeat(12) // 96 chars, 288 bytes
        val name = Downloader.safeName("$title [abc123] thumbnail") + ".jpg"
        assertTrue("got ${utf8(name)} bytes", utf8(name) <= 255)
    }

    @Test fun `cut never splits a code point`() {
        val emoji = "🎬".repeat(10) // 4 bytes each
        assertEquals("🎬🎬", Downloader.truncateUtf8(emoji, 9))
        assertEquals("ação", Downloader.truncateUtf8("ação", 6))
        assertEquals("aç", Downloader.truncateUtf8("ação", 4))
    }

    @Test fun `short ascii names are untouched apart from unsafe characters`() {
        assertEquals("Me at the zoo [jNQXAC9IVRw]", Downloader.safeName("Me at the zoo [jNQXAC9IVRw]"))
        assertEquals("a b c", Downloader.safeName("a/b:c"))
        assertEquals("download", Downloader.safeName("///"))
    }

    @Test fun `custom budget is respected`() {
        assertTrue(utf8(Downloader.safeName("é".repeat(100), maxBytes = 120)) <= 120)
    }
}
