package com.deutschklinik.app.state

enum class Level {
    A1, A2, B1, B2, C1;

    fun title(l: UiLang) = when (this) {
        A1 -> l.t("Beginner", "Einstieg")
        A2 -> l.t("Elementary", "Grundlagen")
        B1 -> l.t("Intermediate", "Mittelstufe")
        B2 -> l.t("Upper intermediate", "Gute Mittelstufe")
        C1 -> l.t("Advanced", "Fortgeschritten")
    }

    /** `LVDESC` (`konto.js`). */
    fun about(l: UiLang) = when (this) {
        A1 -> l.t("First words, first conversations", "Erste Wörter, erste Gespräche")
        A2 -> l.t("Everyday life with confidence", "Sicher im Alltag")
        B1 -> l.t("Work, travel and your opinion", "Beruf, Reisen und die eigene Meinung")
        B2 -> l.t("Discuss, argue, understand the news", "Diskutieren, argumentieren, Nachrichten verstehen")
        C1 -> l.t("Precise, professional, almost native", "Präzise, professionell, fast muttersprachlich")
    }

    companion object { fun of(s: String?): Level? = entries.firstOrNull { it.name == s?.uppercase() } }
}

/** Chapters per level (`js/course-counts.js`); replaced by the live chapter list once it is loaded. */
object CourseCounts {
    data class Count(val grammar: Int, val vocab: Int)
    private val bundled = mapOf(Level.A1 to Count(30, 16), Level.A2 to Count(20, 13), Level.B1 to Count(35, 10), Level.B2 to Count(66, 0), Level.C1 to Count(48, 13))
    fun of(l: Level, catalog: com.deutschklinik.core.grammar.Catalog? = null): Count {
        if (catalog == null) return bundled.getValue(l)
        val cs = catalog.groups.flatMap { it.chapters }.filter { it.level == l.name && !it.ref }
        if (cs.isEmpty()) return bundled.getValue(l)
        return Count(grammar = cs.count { !it.vocab }, vocab = cs.count { it.vocab })
    }
}
