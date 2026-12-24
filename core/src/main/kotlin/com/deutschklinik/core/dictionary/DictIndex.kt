package com.deutschklinik.core.dictionary

import com.deutschklinik.core.JsonScanner
import java.text.Collator
import java.util.Calendar
import java.util.Locale

data class Topic(val id: String, val label: String, val emoji: String)

/** One headword of the index (`E[i]` on the website). */
class Headword(
    val id: Int, val word: String, val syllables: String, val article: String, val pos: String, val topic: String, val core: Boolean, val ai: Boolean = false,
) {
    val plain: String get() = DictText.plainWord(word)
    val posLabel: String get() = POS_LABELS[pos] ?: pos
    /** Function words and notes get no picture (`NOIMG`). */
    val hasPicture: Boolean get() = pos.isNotEmpty() && pos !in NO_PICTURE

    companion object {
        val POS_LABELS = mapOf(
            "n" to "Substantiv", "v" to "Verb", "adj" to "Adjektiv", "adv" to "Adverb", "prp" to "Präp.",
            "kon" to "Konj.", "pro" to "Pron.", "num" to "Num.", "ptk" to "Partikel",
        )
        private val NO_PICTURE = setOf("adv", "prp", "kon", "pro", "ptk", "Artikel", "Fragewort", "Info", "num", "Interjektion")
    }
}

object DictText {
    private val HOMOGRAPH = Regex("[¹²³⁴⁵⁶⁷⁸⁹]")

    /** `fold()`: lower case, umlauts to their vowels, ß to ss, letters and digits only. */
    fun fold(s: String): String {
        val low = s.lowercase(Locale.ROOT)
        val out = StringBuilder(low.length + 1)
        for (c in low) when (c) {
            'ä' -> out.append('a'); 'ö' -> out.append('o'); 'ü' -> out.append('u'); 'ß' -> out.append("ss")
            in 'a'..'z', in '0'..'9' -> out.append(c)
        }
        return out.toString()
    }

    fun withoutHomograph(w: String): String = HOMOGRAPH.replace(w, "")

    /** `plainW()`: the word as it is written and spoken. */
    fun plainWord(w: String): String = withoutHomograph(w).removePrefix("-").removeSuffix("-").trim()

    /** `wordOfDay()`: the same word for everyone on a given day; [month] counts from 0. */
    fun wordOfDayIndex(pool: Int, year: Int, month: Int, day: Int): Int {
        var h = year * 372 + month * 31 + day
        h = (h xor 61) xor (h ushr 16)
        h += h shl 3
        h = h xor (h ushr 4)
        h *= 0x27d4eb2d
        h = h xor (h ushr 15)
        return ((h.toLong() and 0xFFFFFFFFL) % pool).toInt()
    }
}

/** The compact word index (`core.bin`) with everything built from it. Immutable; AI entries make a new one. */
class DictIndex private constructor(
    val entries: List<Headword>, private val folded: List<String>, private val byWord: Map<String, Int>, private val extra: Map<String, Int>,
    val topics: List<Topic>, val counts: Map<String, Int>, val coreSize: Int, val mainCount: Int, private val aiRows: List<String>,
) {
    private val topicMap = topics.associateBy { it.id }
    fun topic(id: String): Topic? = topicMap[id]

    private fun find(word: String): Int? = byWord[word] ?: extra[word]

    fun entry(word: String): Headword? = (find(word) ?: find(DictText.withoutHomograph(word)))?.let(entries::get)
    fun contains(word: String): Boolean = find(word) != null

    /** Words in the word map open their own entry, or the first of several (`wmNode()`). */
    fun mapTarget(word: String): Headword? = (find(word) ?: find("$word¹"))?.let(entries::get)

    /** The definition of an AI entry; the book's definitions come from the big file. */
    fun aiDefinition(e: Headword): String? = if (e.ai) aiRows.getOrNull(e.id - coreSize) else null

    fun search(query: String, limit: Int = 60): List<Headword> {
        val f = DictText.fold(query)
        if (f.isEmpty()) return emptyList()
        val pre = ArrayList<Int>(limit); val sub = ArrayList<Int>()
        for (i in folded.indices) {
            val w = folded[i]
            if (w.startsWith(f)) pre.add(i) else if (sub.size < limit && w.contains(f)) sub.add(i)
            if (pre.size >= limit) break
        }
        return (pre + sub).take(limit).map(entries::get)
    }

    fun wordsIn(topic: String): List<Headword> {
        fun affix(w: String) = if (w.startsWith("-") || w.endsWith("-")) 1 else 0
        val german = Collator.getInstance(Locale.GERMAN)
        return entries.filter { it.topic == topic }.map { it to german.getCollationKey(it.word) }
            .sortedWith { a, b -> (affix(a.first.word) - affix(b.first.word)).takeIf { it != 0 } ?: a.second.compareTo(b.second) }
            .map { it.first }
    }

    fun wordOfDay(now: Calendar = Calendar.getInstance()): Headword? {
        val pool = entries.filter { it.core && (it.pos == "n" || it.pos == "v" || it.pos == "adj") && it.word.none { c -> c in "¹²³" } }
        if (pool.isEmpty()) return null
        return pool[DictText.wordOfDayIndex(pool.size, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH))]
    }

    /** Adds reviewed AI entries after the book's own, which always win (`addAIEntries()`). */
    fun withAi(list: List<AiEntry>): DictIndex {
        val e = ArrayList(entries); val f = ArrayList(folded); val x = HashMap(extra); val rows = ArrayList(aiRows)
        for (a in list) {
            if (byWord.containsKey(a.word) || x.containsKey(a.word)) continue
            val h = Headword(e.size, a.word, a.word, a.article.takeIf { it in ARTICLES }.orEmpty(), AiEntry.POS[a.pos].orEmpty(), "", core = false, ai = true)
            x[a.word] = h.id
            e.add(h); f.add(DictText.fold(a.word)); rows.add(a.definitionHtml())
            for (q in a.queries) if (!byWord.containsKey(q) && !x.containsKey(q)) x[q] = h.id
        }
        return DictIndex(e, f, byWord, x, topics, counts, coreSize, mainCount, rows)
    }

    /** The word someone asked for opens the entry that was made for it, also when that is spelled differently. */
    fun withAlias(asked: String, word: String): DictIndex {
        val i = find(word) ?: return this
        if (asked.isBlank() || find(asked) != null) return this
        return DictIndex(entries, folded, byWord, extra + (asked to i), topics, counts, coreSize, mainCount, aiRows)
    }

    companion object {
        private val ARTICLES = setOf("der", "die", "das")
        val FEATURED = listOf("essen", "natur", "reisen", "arbeit", "gefuehle", "tiere")

        /** `core.bin`, already unzipped: `{e:[[word, syllables, article, pos, topic, page, flags, length]…], c, n, a}`. */
        fun parse(json: ByteArray): DictIndex {
            val entries = ArrayList<Headword>(38_000); val topics = ArrayList<Topic>(); val aliases = ArrayList<Pair<String, String>>()
            var main = -1
            val same = HashMap<String, String>() // articles, word classes and topics repeat thousands of times
            fun one(s: String) = same.getOrPut(s) { s }
            JsonScanner(json).run {
                obj { key ->
                    when (key) {
                        "e" -> array {
                            var w = ""; var sy = ""; var ar = ""; var ps = ""; var cat = ""; var flags = 0
                            array { i ->
                                when (i) {
                                    0 -> w = string(); 1 -> sy = stringOrEmpty(); 2 -> ar = one(stringOrEmpty()); 3 -> ps = one(stringOrEmpty())
                                    4 -> cat = one(stringOrEmpty()); 6 -> flags = int(); else -> skip()
                                }
                            }
                            entries.add(Headword(entries.size, w, if (sy == w || sy.isEmpty()) w else sy, ar, ps, cat, flags and 1 != 0))
                        }
                        "c" -> array {
                            var id = ""; var label = ""; var emoji = ""
                            obj { k -> when (k) { "id" -> id = stringOrEmpty(); "label" -> label = stringOrEmpty(); "emoji" -> emoji = stringOrEmpty(); else -> skip() } }
                            topics.add(Topic(id, label, emoji))
                        }
                        "n" -> main = int()
                        "a" -> obj { old -> aliases.add(old to string()) }
                        else -> skip()
                    }
                }
            }
            if (entries.isEmpty()) throw JsonScanner.Malformed("no entries")
            val index = HashMap<String, Int>(entries.size * 3 / 2); val counts = HashMap<String, Int>()
            for (e in entries) { if (!index.containsKey(e.word)) index[e.word] = e.id; if (e.topic.isNotEmpty()) counts[e.topic] = (counts[e.topic] ?: 0) + 1 }
            for ((old, now) in aliases) if (!index.containsKey(old)) index[now]?.let { index[old] = it }
            for (e in entries) { val p = DictText.withoutHomograph(e.word); if (!index.containsKey(p)) index[p] = e.id }
            return DictIndex(entries, entries.map { DictText.fold(it.word) }, index, emptyMap(), topics, counts, entries.size, if (main < 0) entries.size else main, emptyList())
        }
    }
}
