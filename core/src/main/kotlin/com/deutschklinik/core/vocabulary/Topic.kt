package com.deutschklinik.core.vocabulary

import com.deutschklinik.core.grammar.Block
import com.deutschklinik.core.grammar.Exercise
import com.deutschklinik.core.grammar.SpeakSection
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** A word of an A1–B1 topic with the site's short field names (`grammatik.js`, `renderVocab()`). */
@Serializable
data class TopicWord(
    val w: String, val d: String? = null, val ar: String? = null, val ps: String = "", val pl: String? = null,
    /** Only plural, only singular, reflexive. */
    val pf: Boolean = false, val sg: Boolean = false, val refl: Boolean = false,
    val pres: List<String>? = null, val prt: String? = null, val pp: String? = null, val aux: String? = null,
    val comp: String? = null, val sup: String? = null, val ipa: String? = null,
    val en: List<String> = emptyList(), val g: String = "", val note: String? = null,
    val audioURL: String? = null, val audioFile: String? = null, val examples: List<List<String>> = emptyList(), val picSVG: String? = null,
) {
    /** "sich waschen", "Guten Tag!" */
    val shown: String get() = d?.takeIf { it.isNotEmpty() } ?: if (refl) "sich $w" else w
    val label: String get() = (if (ar.isNullOrEmpty()) "" else "$ar ") + w
    /** Which article's colour the word has; plural words are "die". */
    val tone: String? get() = if (pf) "die" else ar?.takeIf { it.isNotEmpty() }
    val kind: String get() = KINDS[ps].orEmpty()

    /** The line under a picture card (`vsub()`). */
    val line: String get() = when {
        ps == "n" -> when { pf -> "nur Plural"; sg -> "nur Singular"; pl.isNullOrEmpty() -> ""; pl == w -> "die $pl (gleich)"; else -> "die $pl" }
        ps == "v" -> "er/sie " + pres?.getOrNull(2).orEmpty()
        ps == "adj" && !comp.isNullOrEmpty() -> "$comp · ${sup.orEmpty()}"
        else -> kind
    }

    /** The plural as learners' word lists write it: -n, ¨-er, Pl., Sg. (`plNote()`). */
    val plural: String get() {
        if (ps != "n") return ""
        if (pf) return "Pl."; if (sg || pl.isNullOrEmpty()) return "Sg."; if (pl == w) return "-"
        if (pl.startsWith(w)) return "-" + pl.substring(w.length)
        val u = umlaut(w); return if (pl.startsWith(u)) "¨-" + pl.substring(u.length) else "die $pl"
    }

    /** Every form of the word, to mark it in the example sentences (`vforms()`). */
    val forms: Set<String> get() {
        val f = LinkedHashSet<String>(); fun add(s: String?) { if (!s.isNullOrEmpty()) f.add(s) }
        add(w); add(pl); add(prt); add(pp); add(comp); add(sup?.removePrefix("am "))
        pres.orEmpty().forEach { f.add(it.substringBefore(' ')) }; if (!prt.isNullOrEmpty()) f.add(prt.substringBefore(' '))
        if (ps == "n") { f.add(w + "n"); f.add(w + "s"); if (!pl.isNullOrEmpty()) f.add(pl + "n") }
        if (ps == "adj") for (b in f.toList()) for (e in ENDINGS) f.add(b + e)
        if (ps == "v") { val st = w.removeSuffix("n"); for (e in VERB_ENDINGS) f.add(st.removeSuffix("e") + e) }
        return f.mapTo(LinkedHashSet()) { it.lowercase() }
    }

    /** The sentence in pieces; the word itself is marked, also the split-off part of a verb at the end (`vmark()`). */
    fun mark(sentence: String): List<Pair<String, Boolean>> {
        val f = forms; val third = pres?.getOrNull(2).orEmpty(); val split = if (' ' in third) third.split(' ')[1] else ""
        val parts = ArrayList<Pair<String, Boolean>>(); var at = 0                                   // text, is it a word
        for (m in WORD.findAll(sentence)) { if (m.range.first > at) parts.add(sentence.substring(at, m.range.first) to false); parts.add(m.value to true); at = m.range.last + 1 }
        if (at < sentence.length) parts.add(sentence.substring(at) to false)
        val verb = parts.any { it.first.lowercase() in f }; val last = parts.indexOfLast { it.second }
        return parts.mapIndexed { i, (t, word) -> t to (word && (t.lowercase() in f || split.isNotEmpty() && verb && i == last && t == split)) }
    }

    companion object {
        val KINDS = mapOf("n" to "Nomen", "v" to "Verb", "adj" to "Adjektiv", "adv" to "Adverb", "w" to "Fragewort", "intj" to "Gruß", "num" to "Zahl", "prep" to "Präposition", "pron" to "Pronomen", "conj" to "Konjunktion")
        val PERSONS = listOf("ich", "du", "er/sie/es", "wir", "ihr", "sie/Sie")
        val REFLEXIVE = listOf("mich", "dich", "sich", "uns", "euch", "sich")
        private val ENDINGS = listOf("e", "en", "er", "es", "em")
        private val VERB_ENDINGS = listOf("e", "st", "t", "en", "te", "test", "ten", "tet")
        private val WORD = Regex("[A-Za-zÄÖÜäöüß]+")
        private val UMLAUT = Regex("(au|a|o|u)(?=[^aouäöüAOUÄÖÜ]*$)", RegexOption.IGNORE_CASE)
        private val CHANGED = mapOf("au" to "äu", "a" to "ä", "o" to "ö", "u" to "ü", "Au" to "Äu", "A" to "Ä", "O" to "Ö", "U" to "Ü")
        private fun umlaut(w: String): String { val m = UMLAUT.find(w) ?: return w; return w.replaceRange(m.range, CHANGED[m.value] ?: m.value) }
    }
}

@Serializable data class WordSection(val id: String = "", val heading: String = "", val rows: List<List<String>> = emptyList(), val box: List<String> = emptyList())
@Serializable data class TopicTip(val text: String = "", val note: String? = null)

/** A vocabulary topic as the site's script describes it. C1 topics ([version] 2) have [c1Words] and [c1Rounds] instead of the rest. */
@Serializable
data class Topic(
    val version: Int = 1, val n: Int, val topicNo: Int = 0, val level: String = "", val title: String = "", val kicker: String = "", val intro: String = "", val hero: String = "", val heroSVG: String? = null,
    val info: String? = null, val words: List<TopicWord> = emptyList(), val wordlist: List<WordSection> = emptyList(), val tips: List<TopicTip> = emptyList(),
    val exercises: List<Exercise> = emptyList(), val dialogs: List<Block> = emptyList(), val speak: SpeakSection? = null,
    val tagline: String = "", val c1Words: List<WorldWord> = emptyList(), val c1Rounds: List<WorldRound> = emptyList(),
) {
    val byWord: Map<String, TopicWord> by lazy { words.associateBy { it.w } }
    /** The entry a row of the word list means: "der Tisch" and "Tisch" are the same word. */
    fun entry(row: String): TopicWord? = byWord[row] ?: byWord[row.replace(LEADING, "")]
    val groups: List<String> by lazy { words.map { it.g }.distinct() }
    companion object { private val LEADING = Regex("^(der|die|das|sich) ") }
}

@Serializable data class WorldSource(val title: String = "", val author: String? = null, val url: String? = null, val license: String? = null, val translationUrl: String? = null, val translationAuthor: String? = null, val original: String? = null)
@Serializable data class WorldExample(val de: String = "", val en: String? = null, val fragment: Boolean = false, val source: WorldSource? = null)
@Serializable data class WorldRound(val id: String, val title: String = "", val mode: String = "meaning", val wordIds: List<String> = emptyList())

/** A word or phrase of a C1 topic ("Wortwelt"). [payload] is exactly what the website puts on a card. */
@Serializable
data class WorldWord(
    val id: String, val term: String = "", val article: String? = null, val label: String = "", val en: List<String> = emptyList(), val forms: List<String> = emptyList(),
    val note: String? = null, val contrast: String? = null, val pattern: String? = null, val group: String = "", val groups: List<String> = emptyList(),
    val examples: List<WorldExample> = emptyList(), val sources: List<WorldSource> = emptyList(), val page: String? = null, val editorialNote: String? = null, val payload: JsonObject? = null,
)

/** One question of a round, made by the website's own `questions()`. */
@Serializable
data class WorldQuestion(val t: String, val p: String, val o: List<String> = emptyList(), val c: Int = -1, val ans: List<String> = emptyList(), val sub: String = "", val wordId: String, val kind: String = "", val source: WorldSource? = null) {
    /** `grade()`: umlauts, ß, capitals and punctuation don't matter in typed answers. */
    fun right(given: String): Boolean = if (given.isBlank()) false else if (t == "mc") given.toIntOrNull() == c else ans.any { norm(it) == norm(given) }
    val solution: String get() = if (t == "mc") o.getOrElse(c) { "" } else ans.firstOrNull().orEmpty()

    companion object {
        private val DROP = Regex("[.,!?;:„“\"'()]")
        fun norm(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC).trim(com.deutschklinik.core.JsText::isSpace).lowercase(java.util.Locale.GERMAN)
            .replace("ß", "ss").replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace(DROP, "").replace(SPACES, " ")
        private val SPACES = Regex("${com.deutschklinik.core.JsText.WS}+")
    }
}
