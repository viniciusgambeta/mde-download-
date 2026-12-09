package com.medaumexemplo.downloader.detect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionTest {

    private fun ids(text: String) = Suggestion.supportedActions(LinkDetector.detect(text) as Detection.Match).map { it.id }

    @Test fun `youtube keeps every action`() {
        assertEquals(
            listOf(ActionId.VIDEO, ActionId.AUDIO, ActionId.THUMB, ActionId.TRANSCRIPT),
            ids("https://youtu.be/dQw4w9WgXcQ"),
        )
    }

    @Test fun `notification keeps transcript over thumbnail`() {
        val yt = LinkDetector.detect("https://youtu.be/dQw4w9WgXcQ") as Detection.Match
        assertEquals(listOf(ActionId.VIDEO, ActionId.AUDIO, ActionId.TRANSCRIPT), Suggestion.notificationActions(yt).map { it.id })
        val music = LinkDetector.detect("https://music.youtube.com/watch?v=dQw4w9WgXcQ") as Detection.Match
        assertEquals(listOf(ActionId.AUDIO, ActionId.VIDEO, ActionId.THUMB), Suggestion.notificationActions(music).map { it.id })
    }

    @Test fun `transcript is youtube only in v1`() {
        assertEquals(listOf(ActionId.VIDEO, ActionId.AUDIO), ids("https://www.instagram.com/reel/C8xK2pLs4Qe/"))
        assertEquals(listOf(ActionId.VIDEO, ActionId.AUDIO), ids("https://www.tiktok.com/@a/video/723"))
    }

    @Test fun `instagram login actions are hidden`() {
        assertEquals(emptyList<ActionId>(), ids("https://www.instagram.com/fulano/"))
        assertNull(Suggestion.suggestible("https://www.instagram.com/stories/fulano/123/"))
        assertNull(Suggestion.suggestible("https://www.instagram.com/stories/highlights/123/"))
    }

    @Test fun `primary is recomputed after filtering`() {
        val m = Suggestion.suggestible("https://www.instagram.com/reel/C8xK2pLs4Qe/")!!
        val actions = Suggestion.supportedActions(m)
        assertTrue(actions[0].primary)
        assertEquals(1, actions.count { it.primary })
    }

    @Test fun `non links and unsupported links suggest nothing`() {
        assertNull(Suggestion.suggestible("só um texto"))
        assertNull(Suggestion.suggestible("https://www.youtube.com/@canal"))
    }

    @Test fun `copied titles agree in gender and number`() {
        fun title(text: String) = Suggestion.copiedTitle(LinkDetector.detect(text) as Detection.Match)
        assertEquals("Reel do Instagram copiado", title("https://www.instagram.com/reel/C8xK2pLs4Qe/"))
        assertEquals("Vídeo do YouTube copiado", title("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("Short do YouTube copiado", title("https://youtube.com/shorts/abcdefghijk"))
        assertEquals("Música do YouTube Music copiada", title("https://music.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("Playlist do YouTube copiada", title("https://www.youtube.com/playlist?list=PL1"))
        assertEquals("Fotos do TikTok copiadas", title("https://www.tiktok.com/@a/photo/1"))
        assertEquals("Link de example.com copiado", title("https://example.com/v/1"))
    }

    @Test fun `dedupe key ignores tracking parameters`() {
        fun key(text: String) = Suggestion.dedupeKey(LinkDetector.detect(text) as Detection.Match)
        assertEquals(key("https://www.youtube.com/watch?v=jNQXAC9IVRw"), key("https://m.youtube.com/watch?v=jNQXAC9IVRw&pp=abc"))
        assertEquals(key("https://youtu.be/jNQXAC9IVRw?si=x"), key("https://www.youtube.com/watch?v=jNQXAC9IVRw"))
        assertEquals("https://example.com/v/1", key("https://example.com/v/1"))
    }

    @Test fun `short url drops scheme and www`() {
        assertEquals("instagram.com/reel/C8xK2pLs4Qe", Suggestion.shortUrl("https://www.instagram.com/reel/C8xK2pLs4Qe/"))
    }
}
