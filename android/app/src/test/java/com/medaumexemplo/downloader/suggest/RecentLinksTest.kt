package com.medaumexemplo.downloader.suggest

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentLinksTest {

    private var clock = 0L
    private val links = RecentLinks(windowMs = 1000, now = { clock })

    @Test fun `first time is suggested, repeat is not`() {
        assertTrue(links.claim("https://youtu.be/abc"))
        clock = 500
        assertFalse(links.claim("https://youtu.be/abc"))
    }

    @Test fun `trailing slash and case do not make a new link`() {
        assertTrue(links.claim("https://youtu.be/abc/"))
        assertFalse(links.claim("HTTPS://youtu.be/abc"))
    }

    @Test fun `suggested again after the window`() {
        assertTrue(links.claim("https://youtu.be/abc"))
        clock = 1000
        assertTrue(links.claim("https://youtu.be/abc"))
    }

    @Test fun `different links are independent`() {
        assertTrue(links.claim("https://youtu.be/abc"))
        assertTrue(links.claim("https://youtu.be/def"))
    }
}
