package com.medaumexemplo.downloader.clipboard

import com.medaumexemplo.downloader.clipboard.CopySignal.Kind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CopySignalTest {

    private val own = "com.medaumexemplo.downloader"

    private fun event(kind: Kind, texts: List<String> = emptyList(), desc: String? = null, pkg: String = "com.android.chrome") =
        CopySignal.Event(kind, pkg, "android.view.View", texts, desc)

    // Observed on HyperOS 3: the share sheet's copy button carries only a description.
    @Test fun `share sheet copy link click`() =
        assertTrue(CopySignal.isCopy(event(Kind.CLICK, desc = "Copiar link", pkg = "com.android.intentresolver"), own))

    // Observed on HyperOS 3: Chrome's text selection toolbar.
    @Test fun `selection toolbar copy click`() =
        assertTrue(CopySignal.isCopy(event(Kind.CLICK, listOf("Copiar"), "Copiar"), own))

    @Test fun `english and spanish labels`() {
        assertTrue(CopySignal.isCopy(event(Kind.CLICK, listOf("Copy link")), own))
        assertTrue(CopySignal.isCopy(event(Kind.CLICK, listOf("Copy link address")), own))
        assertTrue(CopySignal.isCopy(event(Kind.CLICK, listOf("Copiar enlace")), own))
        assertTrue(CopySignal.isCopy(event(Kind.CLICK, desc = "Copiar endereço do link"), own))
    }

    @Test fun `clicks that are not copies`() {
        assertFalse(CopySignal.isCopy(event(Kind.CLICK, listOf("Compartilhar")), own))
        assertFalse(CopySignal.isCopy(event(Kind.CLICK, listOf("Copyright 2026")), own))
        assertFalse(CopySignal.isCopy(event(Kind.CLICK), own))
        assertFalse(CopySignal.isCopy(event(Kind.CLICK, listOf("Este texto fala sobre como copiar arquivos entre pastas no computador")), own))
    }

    @Test fun `copied toasts and announcements`() {
        assertTrue(CopySignal.isCopy(event(Kind.TOAST, listOf("Link copiado")), own))
        assertTrue(CopySignal.isCopy(event(Kind.ANNOUNCEMENT, listOf("Copied to clipboard")), own))
        assertTrue(CopySignal.isCopy(event(Kind.WINDOW_STATE, listOf("Link copiado para a área de transferência")), own))
    }

    // Observed on HyperOS 3: our own clipboard read produces this system toast; it must not loop.
    @Test fun `clipboard access toast is not a copy`() =
        assertFalse(CopySignal.isCopy(event(Kind.TOAST, listOf("Me dá um Download colou conteúdo da sua área de transferência"), pkg = "android"), own))

    // Observed on HyperOS 3: opening the shade with our suggestion fires this.
    @Test fun `our own suggestion in the notification shade is not a copy`() {
        assertFalse(CopySignal.isCopy(event(Kind.WINDOW_STATE, listOf("Vídeo do YouTube copiado"), pkg = "com.android.systemui"), own))
        assertFalse(CopySignal.isCopy(event(Kind.ANNOUNCEMENT, listOf("Me dá um Download: Vídeo do YouTube copiado"), pkg = "com.android.systemui"), own))
    }

    @Test fun `toasts without copy wording`() =
        assertFalse(CopySignal.isCopy(event(Kind.TOAST, listOf("Download concluído")), own))

    @Test fun `own package is ignored`() =
        assertFalse(CopySignal.isCopy(event(Kind.CLICK, listOf("Copiar"), pkg = own), own))

    @Test fun `other events are ignored`() =
        assertFalse(CopySignal.isCopy(event(Kind.OTHER, listOf("Copiar")), own))
}
