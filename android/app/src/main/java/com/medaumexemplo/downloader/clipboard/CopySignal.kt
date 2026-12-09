package com.medaumexemplo.downloader.clipboard

/**
 * Decides whether an accessibility event means "the user just copied something".
 *
 * HyperOS 3 shows no system "copied" overlay, so the signal comes from the app
 * where the copy happens: a click on a control labelled "Copiar"/"Copy link",
 * or a "Link copiado" toast or announcement. Only the event's own text and
 * description are used; window content is never read.
 */
object CopySignal {

    enum class Kind { CLICK, TOAST, ANNOUNCEMENT, WINDOW_STATE, OTHER }

    data class Event(
        val kind: Kind,
        val packageName: String?,
        val className: String?,
        val texts: List<String>,
        val description: String?,
    )

    private const val MAX_LABEL = 40
    private val COPY_ACTION = Regex("""(^|[^\p{L}])(copiar|copy|copia)([^\p{L}]|$)""", RegexOption.IGNORE_CASE)
    private val COPIED = Regex("""(^|[^\p{L}])(copiad[oa]s?|copied|copiato)([^\p{L}]|$)""", RegexOption.IGNORE_CASE)

    fun isCopy(event: Event, ownPackage: String): Boolean {
        if (event.packageName == ownPackage) return false
        // The notification shade announces our own "… copiado" suggestion as a window change.
        if (event.kind == Kind.WINDOW_STATE && event.packageName == SYSTEM_UI) return false
        if (labels(event).any { it.contains(APP_NAME) }) return false
        return when (event.kind) {
            Kind.CLICK -> labels(event).any { it.length <= MAX_LABEL && COPY_ACTION.containsMatchIn(it) }
            Kind.TOAST, Kind.ANNOUNCEMENT, Kind.WINDOW_STATE -> labels(event).any { COPIED.containsMatchIn(it) }
            Kind.OTHER -> false
        }
    }

    private const val SYSTEM_UI = "com.android.systemui"
    private const val APP_NAME = "Me dá um Download"

    private fun labels(event: Event) = (event.texts + listOfNotNull(event.description))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}
