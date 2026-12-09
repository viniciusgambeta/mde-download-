package com.medaumexemplo.downloader.download

/** Friendly pt-BR messages for yt-dlp failures (port of friendlyError in the desktop engine). */
object ErrorMessages {

    private val TESTS = listOf(
        Regex("private video|video is private|This content is private", RegexOption.IGNORE_CASE) to "Conteúdo privado.",
        Regex("confirm your age|age.restricted|inappropriate for some users", RegexOption.IGNORE_CASE) to "Conteúdo com restrição de idade.",
        Regex("login required|log in|sign in|cookies|rate-limit reached", RegexOption.IGNORE_CASE) to "Esse conteúdo precisa de login.",
        Regex("video unavailable|not available|has been removed|does not exist|404", RegexOption.IGNORE_CASE) to "Conteúdo indisponível ou removido.",
        Regex("Unsupported URL", RegexOption.IGNORE_CASE) to "Esse site ainda não é suportado.",
        Regex("No video formats found|no media|no video in this post", RegexOption.IGNORE_CASE) to "Não encontrei vídeo nesse link.",
        Regex("unable to obtain file audio codec", RegexOption.IGNORE_CASE) to "Esse vídeo não tem áudio.",
        Regex("Unable to extract", RegexOption.IGNORE_CASE) to "O site bloqueou a extração agora. Tenta de novo em instantes.",
        Regex("HTTP Error 403", RegexOption.IGNORE_CASE) to "O site recusou o download agora (erro 403). Tenta de novo.",
        Regex("HTTP Error 429", RegexOption.IGNORE_CASE) to "Muitas requisições seguidas. Tenta de novo em instantes.",
        Regex("getaddrinfo|timed out|Unable to download webpage|connection|Failed to resolve", RegexOption.IGNORE_CASE) to "Falha de conexão com o site.",
    )

    private val TRANSIENT = Regex("""HTTP Error (403|429|5\d\d)|timed out|connection (reset|aborted)|Unable to extract""", RegexOption.IGNORE_CASE)

    fun friendly(stderr: String): String {
        val last = stderr.lines().lastOrNull { it.startsWith("ERROR:") } ?: ""
        TESTS.firstOrNull { it.first.containsMatchIn(last) }?.let { return it.second }
        val cleaned = last
            .replace(Regex("""^ERROR:\s*(\[[^\]]+\]\s*)?([\w-]+:\s*)?"""), "")
            .replace(Regex(""";? please report.*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        return if (cleaned.isNotEmpty()) cleaned.take(140) else "O yt-dlp não conseguiu baixar esse link."
    }

    /** A momentary block or network drop: worth trying again (yt-dlp resumes). */
    fun isTransient(stderr: String) = TRANSIENT.containsMatchIn(stderr)
}
