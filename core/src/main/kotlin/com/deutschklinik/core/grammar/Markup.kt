package com.deutschklinik.core.grammar

/** One stretch of lesson text. [word]: what the dictionary looks up when it is tapped. */
data class Span(
    val text: String,
    /** n, d, a = case colours, e = ending, v = verb, t = separated part. */
    val mark: Char? = null,
    val word: String? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
    val href: String? = null,
)

/** The lessons' small markup: `fmt()` (words can be tapped) and `rich()` (notes with a little HTML), grammatik.js. */
object Markup {
    private val MARK = Regex("\\{([ndaevt]):([^}]*)\\}")
    private val LETTERS = Regex("[A-Za-zÄÖÜäöüß]+")
    private val STEM = Regex("[A-Za-zÄÖÜäöüß]+$")
    private val TAG = Regex("<(/?)([a-zA-Z][a-zA-Z0-9]*)([^>]*)>|&(#?[a-zA-Z0-9]+);")
    private val HREF = Regex("href\\s*=\\s*[\"']([^\"']*)[\"']")
    private const val OPEN = '\uE000'

    fun isTranslated(s: String): Boolean = s.startsWith(OPEN)

    /** German example text: every word can be tapped. A translated text keeps that only for its marked German parts. */
    fun fmt(raw: String): List<Span> = buildList {
        val tap = !isTranslated(raw); val s = Grader.unmark(raw)
        fun words(t: String, on: Boolean, mark: Char? = null) {
            if (t.isEmpty()) return
            if (!on) { add(Span(t, mark)); return }
            var last = 0
            for (m in LETTERS.findAll(t)) {
                if (m.range.first > last) add(Span(t.substring(last, m.range.first), mark))
                add(Span(m.value, mark, m.value)); last = m.range.last + 1
            }
            if (last < t.length) add(Span(t.substring(last), mark))
        }
        var last = 0
        for (m in MARK.findAll(s)) {
            val before = s.substring(last, m.range.first); val kind = m.groupValues[1][0]; val text = m.groupValues[2]
            val stem = if (kind == 'e') STEM.find(before) else null
            if (stem != null) {                                  // an ending on its stem: one word for the dictionary
                words(before.substring(0, stem.range.first), tap)
                add(Span(stem.value, null, stem.value + text)); add(Span(text, 'e', stem.value + text))
            } else {
                words(before, tap)
                if (kind == 'e') add(Span(text, 'e')) else words(text, true, kind)
            }
            last = m.range.last + 1
        }
        words(s.substring(last), tap)
    }

    /** Notes: case marks plus `<b>`, `<i>`, `<s>`, `<a>` and `<br>`; other tags are dropped, their text stays. */
    fun rich(raw: String): List<Span> = buildList {
        val s = Grader.unmark(raw)
        var bold = 0; var italic = 0; var strike = 0; var href: String? = null
        fun put(t: String, mark: Char?) { if (t.isNotEmpty()) add(Span(t, mark, null, bold > 0, italic > 0, strike > 0, href)) }
        fun html(t: String, mark: Char?) {
            var last = 0
            for (m in TAG.findAll(t)) {
                put(t.substring(last, m.range.first), mark); last = m.range.last + 1
                val entity = m.groupValues[4]
                if (entity.isNotEmpty()) { put(entity(entity) ?: m.value, mark); continue }
                val step = if (m.groupValues[1].isEmpty()) 1 else -1
                when (m.groupValues[2].lowercase()) {
                    "b", "strong" -> bold = maxOf(0, bold + step)
                    "i", "em" -> italic = maxOf(0, italic + step)
                    "s", "del" -> strike = maxOf(0, strike + step)
                    "a" -> href = if (step > 0) HREF.find(m.groupValues[3])?.groupValues?.get(1) else null
                    "br" -> put("\n", mark)
                }
            }
            put(t.substring(last), mark)
        }
        var last = 0
        for (m in MARK.findAll(s)) { html(s.substring(last, m.range.first), null); html(m.groupValues[2], m.groupValues[1][0]); last = m.range.last + 1 }
        html(s.substring(last), null)
    }

    /** A cell of a `grid`: with HTML it stays as written, else it is example text. */
    fun cell(s: String): List<Span> = if (Regex("<\\w").containsMatchIn(s)) rich(s) else fmt(s)

    private fun entity(e: String): String? = when {
        e.startsWith("#x", true) -> e.drop(2).toIntOrNull(16)?.let { String(Character.toChars(it)) }
        e.startsWith("#") -> e.drop(1).toIntOrNull()?.let { String(Character.toChars(it)) }
        else -> mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "nbsp" to "\u00A0", "ndash" to "–", "mdash" to "—", "rarr" to "→", "hellip" to "…", "shy" to "\u00AD")[e]
    }

    /** `conjForm()`: where the ending of a verb form starts. */
    fun ending(infinitive: String, form: String): List<Span> {
        if ("{e:" in form) {
            val out = ArrayList<Span>(); var last = 0
            for (m in Regex("\\{e:([^}]*)\\}").findAll(form)) { if (m.range.first > last) out.add(Span(form.substring(last, m.range.first))); out.add(Span(m.groupValues[1], 'e')); last = m.range.last + 1 }
            if (last < form.length) out.add(Span(form.substring(last)))
            return out
        }
        val stem = infinitive.replace(Regex("(e?n)$"), ""); var i = 0
        while (i < form.length && i < stem.length && form[i] == stem[i]) i++
        return listOfNotNull(Span(form.take(i)).takeIf { i > 0 }, Span(form.drop(i), 'e').takeIf { i < form.length })
    }
}
