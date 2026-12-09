package com.medaumexemplo.downloader.detect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkDetectorTest {

    private fun match(text: String): Detection.Match {
        val result = LinkDetector.detect(text)
        assertTrue("expected a match for $text but got $result", result is Detection.Match)
        return result as Detection.Match
    }

    private fun noMatch(text: String?): Detection.NoMatch {
        val result = LinkDetector.detect(text)
        assertTrue("expected no match for $text but got $result", result is Detection.NoMatch)
        return result as Detection.NoMatch
    }

    private fun Detection.Match.ids() = actions.map { it.id }
    private fun Detection.Match.labels() = actions.map { it.label }

    // ---------- extractUrl ----------

    @Test fun `plain text is not a link`() {
        assertNull(noMatch("bom dia, tudo bem?").reason)
        assertNull(noMatch("").reason)
        assertNull(noMatch(null).reason)
        assertNull(noMatch("   ").reason)
    }

    @Test fun `finds the url inside surrounding text`() {
        val m = match("Olha isso: https://youtu.be/dQw4w9WgXcQ muito bom")
        assertEquals("dQw4w9WgXcQ", m.id)
    }

    @Test fun `strips trailing punctuation`() {
        val m = match("(veja https://www.youtube.com/watch?v=dQw4w9WgXcQ).")
        assertEquals("dQw4w9WgXcQ", m.id)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", m.url)
    }

    @Test fun `accepts links without scheme`() {
        val m = match("instagram.com/p/ABC123/")
        assertEquals("post", m.kind)
        assertEquals("https://instagram.com/p/ABC123/", m.url)
    }

    @Test fun `rejects broken urls`() {
        assertNull(LinkDetector.extractUrl("https://"))
        assertNull(LinkDetector.extractUrl("https://:80/x"))
        assertNull(LinkDetector.extractUrl("https://example.com:abc/x"))
    }

    @Test fun `host is matched without www, m and mobile prefixes`() {
        assertEquals("youtube", match("https://m.youtube.com/watch?v=dQw4w9WgXcQ").platform)
        assertEquals("x", match("https://mobile.twitter.com/a/status/1").platform)
        assertEquals("youtube", match("HTTPS://WWW.YOUTUBE.COM/watch?v=dQw4w9WgXcQ").platform)
    }

    // ---------- YouTube ----------

    @Test fun `youtube watch video`() {
        val m = match("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s")
        assertEquals("youtube", m.platform)
        assertEquals("YouTube", m.site)
        assertEquals("video", m.kind)
        assertEquals("Vídeo", m.kindLabel)
        assertEquals(listOf(ActionId.VIDEO, ActionId.AUDIO, ActionId.THUMB, ActionId.TRANSCRIPT), m.ids())
        assertEquals(listOf("Vídeo", "Áudio", "Thumbnail", "Transcrição"), m.labels())
        assertTrue(m.quality)
        assertTrue(m.actions[0].primary)
        assertFalse(m.actions.drop(1).any { it.primary })
    }

    @Test fun `youtu be short host`() {
        val m = match("https://youtu.be/dQw4w9WgXcQ?si=abc")
        assertEquals("dQw4w9WgXcQ", m.id)
        assertEquals("video", m.kind)
    }

    @Test fun `youtube short`() {
        val m = match("https://youtube.com/shorts/abcdefghijk")
        assertEquals("short", m.kind)
        assertEquals("Short", m.kindLabel)
        assertEquals("abcdefghijk", m.id)
    }

    @Test fun `youtube live embed and v paths`() {
        assertEquals("abcdefghij1", match("https://www.youtube.com/live/abcdefghij1").id)
        assertEquals("abcdefghij2", match("https://www.youtube-nocookie.com/embed/abcdefghij2").id)
        assertEquals("abcdefghij3", match("https://www.youtube.com/v/abcdefghij3").id)
    }

    @Test fun `youtube music puts audio first and has no transcript`() {
        val m = match("https://music.youtube.com/watch?v=dQw4w9WgXcQ&feature=share")
        assertEquals("YouTube Music", m.site)
        assertEquals("Música", m.kindLabel)
        assertEquals(listOf(ActionId.AUDIO, ActionId.VIDEO, ActionId.THUMB), m.ids())
    }

    @Test fun `youtube playlist`() {
        val m = match("https://www.youtube.com/playlist?list=PL1234567890")
        assertEquals("playlist", m.kind)
        assertEquals("Playlist", m.kindLabel)
        assertEquals("PL1234567890", m.id)
        assertEquals(listOf(ActionId.PLAYLIST, ActionId.PLAYLIST_AUDIO), m.ids())
        assertEquals(listOf("Playlist inteira", "Só áudio"), m.labels())
    }

    @Test fun `youtube links that are not media`() {
        assertEquals("Cole o link de um vídeo, short ou playlist.", noMatch("https://www.youtube.com/@canal").reason)
        assertEquals("Cole o link de um vídeo, short ou playlist.", noMatch("https://www.youtube.com/watch?v=short").reason)
        assertEquals("Cole o link de um vídeo, short ou playlist.", noMatch("https://www.youtube.com/playlist").reason)
    }

    // ---------- Instagram ----------

    @Test fun `instagram post`() {
        val m = match("https://www.instagram.com/p/C8xK2pLs4Qe/?igsh=xyz")
        assertEquals("instagram", m.platform)
        assertEquals("post", m.kind)
        assertEquals("Post", m.kindLabel)
        assertEquals("C8xK2pLs4Qe", m.id)
        assertEquals(listOf(ActionId.MEDIA), m.ids())
    }

    @Test fun `instagram reel reels and tv`() {
        for (path in listOf("reel", "reels", "tv")) {
            val m = match("https://www.instagram.com/$path/C8xK2pLs4Qe/")
            assertEquals("reel", m.kind)
            assertEquals("Reel", m.kindLabel)
            assertEquals("C8xK2pLs4Qe", m.id)
            assertEquals(listOf(ActionId.VIDEO, ActionId.AUDIO, ActionId.TRANSCRIPT), m.ids())
        }
    }

    @Test fun `instagram user prefixed reel`() {
        val m = match("https://instagram.com/cozinhadamari/reel/C8xK2pLs4Qe")
        assertEquals("reel", m.kind)
        assertEquals("C8xK2pLs4Qe", m.id)
    }

    @Test fun `instagram short host`() {
        assertEquals("post", match("https://instagr.am/p/ABC/").kind)
    }

    @Test fun `instagram story`() {
        val m = match("https://www.instagram.com/stories/@Fulano/3456789012345678901/")
        assertEquals("story", m.kind)
        assertEquals("fulano", m.username)
        assertEquals("3456789012345678901", m.id)
        assertEquals(listOf("Este story", "Todos os stories"), m.labels())
        assertTrue(m.actions.all { it.needsInstagramLogin })
    }

    @Test fun `instagram stories of a user`() {
        val m = match("https://www.instagram.com/stories/fulano/")
        assertEquals("stories", m.kind)
        assertEquals("fulano", m.username)
        assertEquals(listOf(ActionId.STORIES), m.ids())
    }

    @Test fun `instagram highlight`() {
        val m = match("https://www.instagram.com/stories/highlights/17912345678901234/")
        assertEquals("highlight", m.kind)
        assertEquals("Destaque", m.kindLabel)
        assertEquals("17912345678901234", m.id)
        assertEquals(listOf(ActionId.HIGHLIGHT), m.ids())
    }

    @Test fun `instagram profile`() {
        val m = match("https://www.instagram.com/Fulano.Silva/")
        assertEquals("profile", m.kind)
        assertEquals("fulano.silva", m.username)
        assertEquals(listOf(ActionId.AVATAR, ActionId.STORIES), m.ids())
    }

    @Test fun `instagram share link`() {
        val m = match("https://www.instagram.com/share/reel/BAabc123")
        assertEquals("share", m.kind)
        assertEquals("BAabc123", m.id)
        assertEquals(listOf(ActionId.MEDIA), m.ids())
    }

    @Test fun `instagram reserved pages are not profiles`() {
        assertEquals("Cole o link de um post, reel, story ou perfil.", noMatch("https://www.instagram.com/explore/").reason)
        noMatch("https://www.instagram.com/stories/")
        noMatch("https://www.instagram.com/")
        noMatch("https://www.instagram.com/a/b/")
    }

    // ---------- TikTok ----------

    @Test fun `tiktok video`() {
        val m = match("https://www.tiktok.com/@fulano/video/7234567890123456789?is_from_webapp=1")
        assertEquals("tiktok", m.platform)
        assertEquals("video", m.kind)
        assertEquals("Vídeo", m.kindLabel)
        assertEquals("7234567890123456789", m.id)
        assertEquals(listOf(ActionId.VIDEO, ActionId.AUDIO, ActionId.TRANSCRIPT), m.ids())
        assertFalse(m.shortLink)
    }

    @Test fun `tiktok photo`() {
        val m = match("https://www.tiktok.com/@fulano/photo/7234567890123456789")
        assertEquals("photo", m.kind)
        assertEquals("Fotos", m.kindLabel)
        assertEquals(listOf(ActionId.MEDIA, ActionId.AUDIO), m.ids())
    }

    @Test fun `tiktok id keeps only leading digits`() {
        assertEquals("723", match("https://www.tiktok.com/@a/video/723abc").id)
    }

    @Test fun `tiktok short links`() {
        val vm = match("https://vm.tiktok.com/ZMabc123/")
        assertTrue(vm.shortLink)
        assertEquals("ZMabc123", vm.id)
        assertEquals(listOf(ActionId.MEDIA, ActionId.AUDIO, ActionId.TRANSCRIPT), vm.ids())
        assertEquals("ZMxyz", match("https://www.tiktok.com/t/ZMxyz/").id)
    }

    @Test fun `tiktok profile is not a video`() {
        assertEquals("Cole o link de um vídeo do TikTok.", noMatch("https://www.tiktok.com/@fulano").reason)
        noMatch("https://www.tiktok.com/")
    }

    // ---------- X ----------

    @Test fun `x and twitter posts`() {
        for (host in listOf("x.com", "twitter.com", "vxtwitter.com", "fixvx.com", "fxtwitter.com")) {
            val m = match("https://$host/fulano/status/1790000000000000000?s=20")
            assertEquals("x", m.platform)
            assertEquals("X", m.site)
            assertEquals("post", m.kind)
            assertEquals("1790000000000000000", m.id)
            assertEquals(listOf(ActionId.MEDIA, ActionId.AUDIO), m.ids())
        }
    }

    @Test fun `x non post links`() {
        assertEquals("Cole o link de um post do X.", noMatch("https://x.com/fulano").reason)
        noMatch("https://x.com/fulano/status/abc")
    }

    @Test fun `x subdomain is not x`() {
        assertEquals("generic", match("https://api.x.com/fulano/status/1").platform)
    }

    // ---------- Cobalt sites ----------

    @Test fun `cobalt sites`() {
        val cases = mapOf(
            "https://www.facebook.com/watch?v=1" to "facebook",
            "https://fb.watch/abc/" to "facebook",
            "https://www.reddit.com/r/a/comments/b/c/" to "reddit",
            "https://redd.it/abc" to "reddit",
            "https://br.pinterest.com/pin/123/" to "pinterest",
            "https://pinterest.co.uk/pin/123/" to "pinterest",
            "https://pin.it/abc" to "pinterest",
            "https://vimeo.com/22439234" to "vimeo",
            "https://www.twitch.tv/videos/1" to "twitch",
            "https://clips.twitch.tv/abc" to "twitch",
            "https://bsky.app/profile/a/post/b" to "bluesky",
            "https://www.snapchat.com/spotlight/abc" to "snapchat",
            "https://www.dailymotion.com/video/x1" to "dailymotion",
            "https://dai.ly/x1" to "dailymotion",
            "https://www.loom.com/share/abc" to "loom",
            "https://streamable.com/abc" to "streamable",
            "https://fulano.tumblr.com/post/1" to "tumblr",
            "https://www.bilibili.com/video/BV1" to "bilibili",
            "https://b23.tv/abc" to "bilibili",
        )
        for ((url, platform) in cases) {
            val m = match(url)
            assertEquals(url, platform, m.platform)
            assertEquals("media", m.kind)
            assertEquals("Link", m.kindLabel)
            assertTrue(m.cobalt)
            assertEquals(url, listOf(ActionId.MEDIA, ActionId.AUDIO), m.ids())
        }
        assertEquals("Reddit", match("https://redd.it/abc").site)
    }

    @Test fun `soundcloud is audio only`() {
        val m = match("https://soundcloud.com/artista/musica")
        assertEquals("SoundCloud", m.site)
        assertEquals(listOf(ActionId.AUDIO), m.ids())
    }

    // ---------- generic ----------

    @Test fun `any other site goes to yt-dlp`() {
        val m = match("https://www.example.com/videos/42")
        assertEquals("generic", m.platform)
        assertEquals("example.com", m.site)
        assertEquals("Link", m.kindLabel)
        assertEquals(listOf(ActionId.VIDEO, ActionId.AUDIO), m.ids())
        assertTrue(m.quality)
        assertFalse(m.cobalt)
    }

    @Test fun `lookalike hosts are generic`() {
        assertEquals("generic", match("https://notyoutube.com/watch?v=dQw4w9WgXcQ").platform)
        assertEquals("generic", match("https://youtube.com.evil.net/watch?v=dQw4w9WgXcQ").platform)
    }
}
