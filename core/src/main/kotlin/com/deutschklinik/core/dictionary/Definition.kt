package com.deutschklinik.core.dictionary

import com.deutschklinik.core.JsRegex
import com.deutschklinik.core.JsText
import com.deutschklinik.core.JsonScanner
import java.security.MessageDigest

enum class RunStyle { Plain, Bold, Grammar, Italic, Small, Muted, Badge, Link, Source }

/** A piece of text in one style; [href] is set for links (`#/w/…` opens a word, `https://…` a page). */
data class Run(val text: String, val style: RunStyle = RunStyle.Plain, val href: String = "")

/** [key] is the example's name in the English files, for example `e0:1`. */
class DictExample(val key: String, val runs: List<Run>, val plain: String)

class DictSense(
    val key: String, val number: String?, /** The meaning as the English files know it. */ val plain: String, val meaning: List<Run>, val examples: List<DictExample>, val compounds: List<List<Run>>, val notes: List<List<Run>>,
)

/** A definition taken apart the way `fmtDef()` shows it. */
class Definition(
    val star: Boolean, /** "abgeleitet von …" and notes: shown as one line. */ val notice: List<Run>?,
    val grammar: List<Run>, val senses: List<DictSense>, val idioms: List<List<Run>>, val idiomRest: DictSense?, val derived: List<Run>,
)

enum class Relation(val key: String, val max: Int, val en: String, val de: String, val oneEn: String, val oneDe: String) {
    Synonym("s", 5, "Similar words", "Synonyme", "Similar word", "Synonym"),
    Opposite("g", 3, "Opposites", "Gegenteil", "Opposite", "Gegenteil"),
    Family("f", 5, "Word family", "Wortfamilie", "Word family", "Wortfamilie"),
    Related("n", 7, "Related ideas", "Ähnliche Bedeutung", "Related idea", "Ähnliche Bedeutung"),
}

/** One row of `defs.bin`: `[html, related words, {s, g, f, n}]`. */
class DefRow(val html: String, val map: Map<Relation, List<String>>) {
    /** Words around the entry in the word map: one of each kind in turn, up to [limit] (`wordMap()`). */
    fun orbit(limit: Int, known: (String) -> Boolean): List<Pair<String, Relation>> {
        val groups = Relation.entries.map { r -> r to map[r].orEmpty().filter(known).take(r.max) }.filter { it.second.isNotEmpty() }
        val out = ArrayList<Pair<String, Relation>>(); val seen = HashSet<String>()
        for (i in 0 until 7) for ((r, words) in groups) { val w = words.getOrNull(i) ?: continue; if (out.size < limit && seen.add(w)) out.add(w to r) }
        return out
    }

    companion object {
        fun parse(json: ByteArray): DefRow {
            var html = ""; var related = emptyList<String>(); var map: Map<Relation, List<String>>? = null
            fun JsonScanner.words(): List<String> {
                if (peek() != '[') { skip(); return emptyList() }
                val out = ArrayList<String>()
                array { if (peek() == '[') array { i -> if (i == 0) out.add(stringOrEmpty()) else skip() } else out.add(stringOrEmpty()) }
                return out.filter { it.isNotEmpty() }
            }
            JsonScanner(json).run {
                array { i ->
                    when (i) {
                        0 -> html = stringOrEmpty()
                        1 -> related = words()
                        2 -> if (peek() == '{') { val m = HashMap<Relation, List<String>>(); obj { k -> val r = Relation.entries.firstOrNull { it.key == k }; if (r == null) skip() else m[r] = words() }; map = m } else skip()
                        else -> skip()
                    }
                }
            }
            val m = map.orEmpty()
            return DefRow(html, if (m.containsKey(Relation.Family)) m else m + (Relation.Family to related))
        }
    }
}

object DefinitionParser {
    private val STAR = JsRegex.of("""^\s*<span class="core"[^>]*>★</span>\s*""")
    private val HAS_STAR = JsRegex.of("""^\s*<span class="core"""")
    private val HEADWORD = JsRegex.of("""^\s*<b>[^<]*</b>\s*""")
    private val IDIOMS = JsRegex.of("""<span class="sq"></span>\s*(?:<small>)?\s*(?:<b>)?\s*ID\b""")
    private val IDIOM_BOX = JsRegex.of("""^<span class="sq"></span>\s*""")
    private val IDIOM_ID = JsRegex.of("""\bID\s*""")
    private val NUMBER = JsRegex.of("""<span class="sn">(\d+)</span>""")
    private val HEAD = JsRegex.of("""^(\s*(\[[^\]]*\]?|[^\s<]*\]|<i class="g">[^<]*</i>|<small>[^<]*</small>|\((?:[^()]|\([^()]*\))*\)|[;,]))+""")
    private val PARTS = JsRegex.of("""<span class="kb">K</span>|<span class="ib">i</span>|(?:<small>)?\|(?:</small>)?|•\s*(?=hierzu|zu\s*[\d(])""")
    private val SOURCE = JsRegex.of("""<a class="exsrc"[\s\S]*?</a>""".replace("[\\s\\S]", "(?s:.)"))
    private val TAGS = Regex("<[^>]*>")
    private val SPACES = JsRegex.of("""\s+""")
    private val ENTITY = Regex("&(#x[0-9a-f]+|#[0-9]+|amp|lt|gt|quot|apos|nbsp);", RegexOption.IGNORE_CASE)
    private val TAG = Regex("<(/?)([a-zA-Z0-9]+)([^>]*)>")
    private val ATTR_CLASS = Regex("""\bclass\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
    private val ATTR_HREF = Regex("""\bhref\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
    private val IDIOM_SPLIT = JsRegex.of(""";\s*(?=<b>)""")
    private val DERIVED_LEAD = JsRegex.of("""^(hierzu|zu)\s*""")

    fun entities(s: String): String = if ('&' !in s) s else ENTITY.replace(s) { m ->
        val k = m.groupValues[1].lowercase()
        when {
            k.startsWith("#") -> (if (k[1] == 'x') k.drop(2).toIntOrNull(16) else k.drop(1).toIntOrNull())?.takeIf { it in 1..0x10FFFF }?.let { String(Character.toChars(it)) }.orEmpty()
            else -> when (k) { "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; else -> " " }
        }
    }

    /** `plain()` in `js/dictionary-english.js`. */
    fun plain(html: String): String = JsText.trim(SPACES.replace(entities(TAGS.replace(html, " ")), " "))

    /** The name of a definition's English version: SHA-256 of `JSON.stringify([word, definition])`. */
    fun fingerprint(word: String, html: String): String =
        MessageDigest.getInstance("SHA-256").digest("[${jsString(word)},${jsString(html)}]".encodeToByteArray()).joinToString("") { "%02x".format(it) }

    private fun jsString(s: String): String {
        val out = StringBuilder(s.length + 16).append('"')
        for ((i, c) in s.withIndex()) when {
            c == '"' -> out.append("\\\""); c == '\\' -> out.append("\\\\")
            c == '\b' -> out.append("\\b"); c == '\u000C' -> out.append("\\f"); c == '\n' -> out.append("\\n"); c == '\r' -> out.append("\\r"); c == '\t' -> out.append("\\t")
            c < ' ' -> out.append("\\u%04x".format(c.code))
            c.isHighSurrogate() && s.getOrNull(i + 1)?.isLowSurrogate() != true || c.isLowSurrogate() && s.getOrNull(i - 1)?.isHighSurrogate() != true -> out.append("\\u%04x".format(c.code))
            else -> out.append(c)
        }
        return out.append('"').toString()
    }

    /** `gloss()`: the first meaning without headword, pronunciation, forms and labels, at most 150 characters. */
    fun gloss(html: String): String {
        var h = HEADWORD_ONLY.replace(STAR.replace(html, ""), "")
        val k = h.indexOf(FIRST)
        h = if (k >= 0) h.substring(k + FIRST.length) else HEAD.replace(h, "")
        var t = TAGS.replace(KB.replace(NUMBER.replace(h, " ¶ "), " ¶ "), " ")
        t = JsText.trim(SPACES.replace(entities(t), " "))
        t = JsText.trim(GLOSS_LEAD.replace(t.split(" ¶ ", " | ")[0], ""))
        return if (t.length > 150) CUT.replace(t.take(148), "") + " …" else t
    }
    private const val FIRST = """<span class="sn">1</span>"""
    private val HEADWORD_ONLY = JsRegex.of("""^\s*<b>[^<]*</b>""")
    private val KB = Regex("""<span class="kb">K</span>""")
    private val GLOSS_LEAD = JsRegex.of("""^[;,:\s]+""")
    private val CUT = JsRegex.of("""\s\S*$""")

    /** Plain example sentences (`examples()`), used for picture searches. */
    fun examples(html: String, n: Int): List<String> = EXAMPLES.findAll(html).map { JsText.trim(it.groupValues[1]) }.distinct().take(n).toList()
    private val EXAMPLES = JsRegex.of("""(?:<small>)?\|(?:</small>)?\s*<i class="g">([^<]{3,})</i>""")

    private class Parts(val def: String, val examples: List<String>, val compounds: List<String>, val notes: List<String>, val derived: List<String>)

    private fun split(html: String): Parts {
        val def = StringBuilder()
        val lists = Array(4) { ArrayList<StringBuilder>() } // examples, compounds, notes, derived
        var into: StringBuilder = def
        var at = 0
        for (m in PARTS.findAll(html)) {
            into.append(html, at, m.range.first)
            val t = m.value
            val list = lists[if (t.startsWith("<span class=\"kb\"")) 1 else if (t.startsWith("<span class=\"ib\"")) 2 else if (t.startsWith("•")) 3 else 0]
            into = StringBuilder().also(list::add)
            at = m.range.last + 1
        }
        into.append(html, at, html.length)
        fun clean(l: List<StringBuilder>) = l.map { JsText.trim(it.toString()) }.filter { JsText.trim(TAGS.replace(it, "")).isNotEmpty() }
        return Parts(JsText.trim(def.toString()), clean(lists[0]), clean(lists[1]), clean(lists[2]), clean(lists[3]))
    }

    private fun sense(html: String, index: Int, number: String?, derived: MutableList<String>): DictSense? {
        val p = split(html)
        derived.addAll(p.derived)
        if (plain(p.def).isEmpty() && p.examples.isEmpty() && p.compounds.isEmpty() && p.notes.isEmpty()) return null
        val ex = p.examples.map { it to plain(SOURCE.replace(it, "")) }.filter { it.second.isNotEmpty() }
        return DictSense("s$index", number, plain(p.def), runs(p.def), ex.mapIndexed { i, (raw, text) -> DictExample("e$index:$i", runs(raw), text) }, p.compounds.map(::runs), p.notes.map(::runs))
    }

    /** `source()` in `js/dictionary-english.js`: every meaning and example with its key in the English files. */
    fun english(html: String): List<Pair<String, String>> {
        val d = parse(html, "")
        return d.senses.flatMap { s -> listOfNotNull((s.key to s.plain).takeIf { s.plain.isNotEmpty() }) + s.examples.map { it.key to it.plain } }
    }

    fun parse(html: String, pos: String): Definition {
        val star = HAS_STAR.containsMatchIn(html)
        var h = HEADWORD.replace(STAR.replace(html, ""), "")
        if ("abgeleitet von" in h || pos == "Info") return Definition(star, runs(h), emptyList(), emptyList(), emptyList(), null, emptyList())
        var idioms = ""
        IDIOMS.find(h)?.let { idioms = IDIOM_ID.replaceFirst(IDIOM_BOX.replace(h.substring(it.range.first), ""), ""); h = h.substring(0, it.range.first) }

        val numbers = NUMBER.findAll(h).toList()
        val derived = ArrayList<String>(); val senses = ArrayList<DictSense>(); val head: String
        if (numbers.isNotEmpty()) {
            head = h.substring(0, numbers[0].range.first)
            numbers.forEachIndexed { i, m ->
                sense(h.substring(m.range.last + 1, numbers.getOrNull(i + 1)?.range?.first ?: h.length), i, m.groupValues[1], derived)?.let(senses::add)
            }
        } else {
            head = HEAD.find(h)?.value.orEmpty()
            sense(h.substring(head.length), 0, null, derived)?.let(senses::add)
        }

        var list = emptyList<List<Run>>(); var rest: DictSense? = null
        if (plain(idioms).isNotEmpty()) {
            val p = split(idioms)
            list = p.def.split(IDIOM_SPLIT).map(JsText::trim).filter { plain(it).isNotEmpty() }.map(::runs)
            val ex = p.examples.mapIndexed { i, x -> DictExample("idiom:$i", runs(x), plain(SOURCE.replace(x, ""))) }
            if (ex.isNotEmpty() || p.compounds.isNotEmpty() || p.notes.isNotEmpty()) rest = DictSense("idiom", null, "", emptyList(), ex, p.compounds.map(::runs), p.notes.map(::runs))
            derived.addAll(p.derived)
        }
        // The headword's own bold forms are hidden in the grammar line (`.dgram b{display:none}`).
        val grammar = runs(head).filter { it.style != RunStyle.Bold }.let { if (it.joinToString("") { r -> r.text }.isBlank()) emptyList() else it }
        return Definition(star, null, grammar, senses, list, rest, runs(DERIVED_LEAD.replace(derived.joinToString(" · "), "")))
    }

    /** Text with styles. Only the markup the site's own sanitizer lets through has a meaning here; the rest is dropped. */
    fun runs(html: String): List<Run> {
        val out = ArrayList<Run>(); val stack = ArrayList<Run>()
        var at = 0; var skipping: String? = null
        fun text(raw: String) {
            if (raw.isEmpty() || skipping != null) return
            val t = SPACES.replace(entities(raw), " ")
            val s = stack.lastOrNull() ?: PLAIN
            val last = out.lastOrNull()
            if (last != null && last.style == s.style && last.href == s.href) out[out.lastIndex] = last.copy(text = last.text + t) else out.add(s.copy(text = t))
        }
        for (m in TAG.findAll(html)) {
            text(html.substring(at, m.range.first)); at = m.range.last + 1
            val closing = m.groupValues[1] == "/"; val name = m.groupValues[2].lowercase(); val attrs = m.groupValues[3]
            if (skipping != null) { if (closing && name == skipping) skipping = null; continue }
            if (name == "script" || name == "style" || name == "template") { if (!closing) skipping = name; continue }
            if (name !in STYLED) continue
            if (closing) { stack.removeLastOrNull(); continue }
            fun attr(r: Regex) = r.find(attrs)?.let { entities(it.groupValues[1].ifEmpty { it.groupValues[2] }) }.orEmpty()
            val cls = attr(ATTR_CLASS)
            stack.add(when (name) {
                "b" -> Run("", RunStyle.Bold)
                "i" -> Run("", if (cls == "g") RunStyle.Grammar else RunStyle.Italic)
                "small" -> Run("", RunStyle.Small)
                "a" -> { val h = attr(ATTR_HREF); val ok = h.startsWith("#/w/") || h.startsWith("https://") || h.startsWith("http://")
                    if (cls == "exsrc") Run("", RunStyle.Source, if (ok) h else "") else if (ok) Run("", RunStyle.Link, h) else stack.lastOrNull() ?: PLAIN }
                else -> when (cls) { "sn", "kb", "ib", "sb", "core" -> Run("", RunStyle.Badge); "muted" -> Run("", RunStyle.Muted); else -> stack.lastOrNull() ?: PLAIN }
            })
        }
        text(html.substring(at))
        while (out.isNotEmpty() && out[0].text.isBlank()) out.removeAt(0)
        while (out.isNotEmpty() && out.last().text.isBlank()) out.removeAt(out.lastIndex)
        if (out.isNotEmpty()) { out[0] = out[0].copy(text = out[0].text.trimStart()); out[out.lastIndex] = out.last().copy(text = out.last().text.trimEnd()) }
        return out
    }
    private val PLAIN = Run("")
    private val STYLED = setOf("b", "i", "small", "span", "a")
}
