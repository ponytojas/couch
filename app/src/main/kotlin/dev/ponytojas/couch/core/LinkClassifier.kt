package dev.ponytojas.couch.core

enum class LinkKind {
    /** `intent:...#Intent;...;end` or an http(s) link carrying `#Intent;`: URI_INTENT_SCHEME. */
    INTENT_SCHEME,
    /** Plain http(s): ACTION_VIEW + setPackage(program package). */
    HTTP,
    OTHER,
    EMPTY,
}

object LinkClassifier {
    fun classify(link: String?): LinkKind {
        val s = link?.trim().orEmpty()
        if (s.isEmpty()) return LinkKind.EMPTY
        if (s.startsWith("intent:", ignoreCase = true) || s.contains("#Intent;")) {
            return LinkKind.INTENT_SCHEME
        }
        if (
            s.startsWith("https://", ignoreCase = true) ||
                s.startsWith("http://", ignoreCase = true)
        ) {
            return LinkKind.HTTP
        }
        return LinkKind.OTHER
    }
}
