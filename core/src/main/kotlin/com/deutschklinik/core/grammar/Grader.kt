package com.deutschklinik.core.grammar

import com.deutschklinik.core.JsText
import com.deutschklinik.core.JsText.WS

/** A piece of a sentence: plain text, a gap to fill, a choice, or a phrase whose case is asked for. */
sealed interface Seg {
    data class Text(val text: String) : Seg
    data class Gap(val index: Int, val ok: List<String>, val hint: String?) : Seg
    data class Pick(val index: Int, val options: List<String>) : Seg { val right: String get() = options.first() }
    data class Tag(val index: Int, val case: String, val text: String) : Seg
}

sealed interface Item {
    val scene: String?

    data class Fill(val raw: String, val lead: String?, val segs: List<Seg>, override val scene: String?, val pic: String?) : Item {
        val gaps = segs.filterIsInstance<Seg.Gap>()
    }
    data class Choice(val raw: String, val segs: List<Seg>, override val scene: String?, val pic: String?) : Item {
        val picks = segs.filterIsInstance<Seg.Pick>()
    }
    data class Cases(val raw: String, val segs: List<Seg>, override val scene: String?) : Item {
        val tags = segs.filterIsInstance<Seg.Tag>()
    }
    data class Type(val q: String, val pre: String, val end: String, val ok: List<String>, val long: Boolean, val rows: Int, val start: String, override val scene: String?) : Item
    data class Order(val tiles: List<String>, val ok: List<String>, val end: String, override val scene: String?) : Item
    data class Match(val left: String, val right: String, override val scene: String?) : Item
    data class Select(val q: String, val options: List<String>, val ok: List<String>, override val scene: String?) : Item
    data class Free(val q: String, val placeholder: String, override val scene: String?) : Item
}

/** `itemHTML` in grammatik.js: the little sentence language `[[a|b]]`, `((a|b))`, `{n:…}`. */
object ItemParser {
    private val pic = Regex("^\\{p:[^}]*\\}$WS*")
    private val lead = Regex("^\\(([^)]*)\\)$WS*")
    private val gap = Regex("\\[\\[([^\\]]*)\\]\\]")
    private val pick = Regex("\\(\\(([^)]*)\\)\\)")
    private val tag = Regex("\\{([nda]):([^}]*)\\}")

    fun parse(kind: ExType, r: RawItem): Item = when (kind) {
        ExType.fill -> fill(r.str.orEmpty(), r.sceneSVG, r.picSVG)
        ExType.choice -> choice(r.str.orEmpty(), r.sceneSVG, r.picSVG)
        ExType.cases -> cases(r.str.orEmpty(), r.sceneSVG)
        ExType.type -> Item.Type(r.q.orEmpty(), r.pre.orEmpty(), r.end.orEmpty(), r.ok.orEmpty(), r.long == true, r.rows ?: 6, r.start.orEmpty(), r.sceneSVG)
        ExType.order -> Item.Order(r.tiles.orEmpty(), r.ok.orEmpty(), r.end.orEmpty(), r.sceneSVG)
        ExType.match -> Item.Match(r.l.orEmpty(), r.r.orEmpty(), r.sceneSVG)
        ExType.select -> Item.Select(r.q.orEmpty(), r.options.orEmpty(), r.ok.orEmpty(), r.sceneSVG)
        ExType.free -> Item.Free(r.q.orEmpty(), r.ph.orEmpty(), r.sceneSVG)
    }

    fun fill(raw: String, scene: String? = null, picture: String? = null): Item.Fill {
        var s = raw.replaceFirst(pic, "")
        val h = lead.find(s)
        if (h != null) s = s.substring(h.range.last + 1)
        var n = 0
        val segs = split(s, gap) { m ->
            var a = m.groupValues[1]
            var hint: String? = null
            if (a.startsWith("^")) { a = a.substring(1); hint = a.take(1).ifEmpty { null } }
            Seg.Gap(n++, a.split("|"), hint)
        }
        return Item.Fill(raw, h?.groupValues?.get(1), segs, scene, picture)
    }

    fun choice(raw: String, scene: String? = null, picture: String? = null): Item.Choice {
        var n = 0
        return Item.Choice(raw, split(raw.replaceFirst(pic, ""), pick) { Seg.Pick(n++, it.groupValues[1].split("|")) }, scene, picture)
    }

    fun cases(raw: String, scene: String? = null): Item.Cases {
        var n = 0
        return Item.Cases(raw, split(raw, tag) { Seg.Tag(n++, it.groupValues[1], it.groupValues[2]) }, scene)
    }

    private fun split(s: String, re: Regex, make: (MatchResult) -> Seg): List<Seg> = buildList {
        var at = 0
        for (m in re.findAll(s)) {
            if (m.range.first > at) add(Seg.Text(s.substring(at, m.range.first)))
            add(make(m))
            at = m.range.last + 1
        }
        if (at < s.length) add(Seg.Text(s.substring(at)))
    }
}

/** What the learner has put into one item. */
sealed interface Answer {
    data class Texts(val values: List<String>) : Answer                     // fill, choice, cases ("n", "d", "a" or "")
    data class Text(val value: String) : Answer                             // type, free
    data class Placed(val tiles: List<String>, val left: Int) : Answer      // order
    data class Letter(val index: Int?) : Answer                             // match: position among the shown options
    data class Picks(val indices: Set<Int>) : Answer                        // select

    companion object {
        fun empty(item: Item): Answer = when (item) {
            is Item.Fill -> Texts(List(item.gaps.size) { "" })
            is Item.Choice -> Texts(List(item.picks.size) { "" })
            is Item.Cases -> Texts(List(item.tags.size) { "" })
            is Item.Type -> Text(item.start)
            is Item.Order -> Placed(emptyList(), item.tiles.size)
            is Item.Match -> Letter(null)
            is Item.Select -> Picks(emptySet())
            is Item.Free -> Text("")
        }
    }
}

/**
 * The website's grader (`answers`, `check`, `solText` in grammatik.js), rule for rule. The parity test feeds the same
 * answers to the site's own code and to this object.
 */
object Grader {
    const val DEFAULT_PASS = 0.7
    const val LETTERS = "abcdefghijklmnop"
    val caseNames = mapOf("n" to "Nominativ", "d" to "Dativ", "a" to "Akkusativ")

    private val picMark = Regex("\\{p:[^}]*\\}$WS*")
    private val caseMark = Regex("\\{[ndaevt]:([^}]*)\\}")
    private val pickMark = Regex("\\(\\(([^|)]*)[^)]*\\)\\)")
    private val gapMark = Regex("\\[\\[([^\\]|]*)[^\\]]*\\]\\]")
    private val brackets = Regex("[\\[\\]]")
    private val punct = Regex("[.,!?;:„“\"'»«]")
    private val punctNoComma = Regex("[.!?;:„“\"'»«]")
    private val punctNoApos = Regex("[.,!?;:„“\"»«]")
    private val punctNoAposComma = Regex("[.!?;:„“\"»«]")
    private val apostrophes = Regex("[’‘ʼ´`]")
    private val comma = Regex("$WS*,$WS*")
    private val leadHint = Regex("^\\([^)]*\\)$WS*")
    private val help = Regex("[\\uE000\\uE001]")

    /** The language markers `LessonHelp.view` puts around translated texts. */
    fun unmark(s: String): String = help.replace(s, "")

    /** Markup removed: what is read aloud. */
    fun plain(s: String): String = unmark(s).replace(picMark, "").replace("[[^", "[[").replace(caseMark, "$1")
        .replace(pickMark, "$1").replace(gapMark, "$1").replace(brackets, "")

    fun norm(s: String): String = JsText.squeeze(punct.replace(s, " "))

    fun sentenceNorm(s: String, commas: Boolean = false, apos: Boolean = false): String = when {
        apos -> {
            val t = (if (commas) punctNoAposComma else punctNoApos).replace(apostrophes.replace(JsText.nfc(s), "'"), " ")
            JsText.squeeze(if (commas) comma.replace(t, ", ") else t)
        }
        commas -> JsText.squeeze(comma.replace(punctNoComma.replace(JsText.nfc(s), " "), ", "))
        else -> norm(s)
    }

    data class ItemResult(
        val ok: Boolean,
        val given: String,
        val empty: Boolean,
        /** Right except for capital letters: counts, with a note. */
        val ci: Boolean = false,
        /** Only for gaps: how many are right, of how many. */
        val points: Int? = null,
        val total: Int? = null,
        val gapRight: List<Boolean> = emptyList(),
    )

    data class Result(val items: List<ItemResult>, val score: Int, val total: Int, val pass: Double) {
        val empty: Boolean get() = items.all { it.empty }
        val ratio: Double get() = if (total > 0) score.toDouble() / total else 0.0
        val passed: Boolean get() = total > 0 && ratio >= pass
        val percent: Int get() = JsText.percent(score, total)
    }

    fun grade(x: Exercise, items: List<Item>, answers: List<Answer>, options: List<String> = emptyList(), pass: Double = DEFAULT_PASS): Result {
        val res = items.mapIndexed { i, it -> item(x, it, answers.getOrNull(i) ?: Answer.empty(it), options) }
        val score = res.sumOf { if (x.perGap && it.points != null) it.points else if (it.ok) 1 else 0 }
        val total = res.sumOf { if (x.perGap && (it.total ?: 0) > 0) it.total!! else 1 }
        return Result(res, score, total, pass)
    }

    fun item(x: Exercise, item: Item, answer: Answer, options: List<String> = emptyList()): ItemResult = when (item) {
        is Item.Select -> {
            val on = (answer as? Answer.Picks)?.indices.orEmpty()
            val given = item.options.filterIndexed { i, _ -> i in on }
            ItemResult(given.size == item.ok.size && item.ok.all { it in given }, given.joinToString(" | "), given.isEmpty())
        }
        is Item.Cases -> {
            val v = answer.texts(item.tags.size)
            val right = item.tags.mapIndexed { i, t -> v[i] == t.case }
            ItemResult(right.all { it }, v.joinToString("") { it.ifEmpty { "-" } }, v.all { it.isEmpty() }, gapRight = right)
        }
        is Item.Choice -> {
            val v = answer.texts(item.picks.size)
            val right = item.picks.mapIndexed { i, p -> v[i] == p.right }
            ItemResult(right.all { it }, v.joinToString("|"), v.all { it.isEmpty() }, points = right.count { it }, total = right.size, gapRight = right)
        }
        is Item.Order -> {
            val a = answer as? Answer.Placed
            val v = a?.tiles.orEmpty().joinToString(" ")
            ItemResult(v in item.ok && a?.left == 0, v, v.isEmpty())
        }
        is Item.Fill -> {
            val typed = answer.texts(item.gaps.size)
            var ci = false
            val values = ArrayList<String>()
            val right = item.gaps.mapIndexed { i, g ->
                var v = JsText.trim(typed[i])
                val h = g.hint
                if (h != null && v.isNotEmpty() && g.ok.none { it.lowercase() == v.lowercase() } && g.ok.any { it.lowercase() == (h + v).lowercase() }) v = h + v
                values += v
                val exact = v in g.ok
                val loose = !x.strictCase && !exact && g.ok.any { it.lowercase() == v.lowercase() }
                if (loose) ci = true
                exact || loose
            }
            ItemResult(right.all { it }, values.joinToString("|"), values.all { it.isEmpty() }, ci, right.count { it }, right.size, right)
        }
        is Item.Match -> {
            val v = (answer as? Answer.Letter)?.index?.let { options.getOrNull(it) }
            ItemResult(v != null && v == item.right, v.orEmpty(), v == null)
        }
        is Item.Type -> {
            val raw = (answer as? Answer.Text)?.value.orEmpty()
            val v = sentenceNorm(raw, x.commas, x.apostrophe)
            val ok = item.ok.map { sentenceNorm(it, x.commas, x.apostrophe) }
            val exact = v in ok
            val loose = !x.strictCase && !exact && ok.any { it.lowercase() == v.lowercase() }
            ItemResult(exact || loose, JsText.trim(raw), v.isEmpty(), loose)
        }
        is Item.Free -> ItemResult(false, "", true)
    }

    private fun Answer.texts(n: Int): List<String> = (this as? Answer.Texts)?.values.orEmpty().let { v -> List(n) { v.getOrElse(it) { "" } } }

    /** `solText` without its "Richtig: ", which the page adds in its own language. */
    fun solution(item: Item, options: List<String> = emptyList()): String = when (item) {
        is Item.Select -> item.ok.joinToString(" · ")
        is Item.Cases -> item.tags.joinToString(" · ") { "${it.text} = ${caseNames[it.case]}" }
        is Item.Choice -> plain(item.raw)
        is Item.Match -> options.indexOf(item.right).let { if (it in LETTERS.indices) "${LETTERS[it]}) ${item.right}" else item.right }
        is Item.Order -> item.ok.firstOrNull().orEmpty() + item.end
        is Item.Fill -> plain(leadHint.replaceFirst(item.raw, ""))
        is Item.Type -> "${item.pre} ${item.ok.firstOrNull().orEmpty()}${item.end}".let { if (item.pre.isEmpty()) it.substring(1) else it }
        is Item.Free -> ""
    }

    /** What stands in the fields once "Lösung zeigen" was pressed. */
    fun solved(item: Item, answer: Answer, options: List<String> = emptyList()): Answer = when (item) {
        is Item.Fill -> Answer.Texts(item.gaps.mapIndexed { i, g ->
            val v = (answer as? Answer.Texts)?.values?.getOrNull(i).orEmpty()
            if (g.ok.any { it.lowercase() == JsText.trim(v).lowercase() }) v else g.ok.first()
        })
        is Item.Choice -> Answer.Texts(item.picks.map { it.right })
        is Item.Cases -> Answer.Texts(item.tags.map { it.case })
        is Item.Match -> Answer.Letter(options.indexOf(item.right).takeIf { it >= 0 })
        is Item.Select -> Answer.Picks(item.options.indices.filter { item.options[it] in item.ok }.toSet())
        else -> answer
    }

    /** Order tiles are never shown already in the right order (five tries, as on the site). */
    fun shuffledTiles(item: Item.Order, random: kotlin.random.Random = kotlin.random.Random): List<String> {
        var t = item.tiles.shuffled(random)
        var k = 0
        while (k < 5 && t == item.tiles) { t = item.tiles.shuffled(random); k++ }
        return t
    }
}

/** `findWord`: which dictionary forms a tapped word could belong to, best first. */
object Lemmas {
    private val base: Map<String, List<String>> = buildMap {
        fun all(target: String, vararg w: String) = w.forEach { put(it, target.split(",")) }
        all("der", "dem", "den", "des", "die", "das"); all("ein", "einem", "einen", "einer", "eine", "eines")
        all("ich", "mir", "mich"); all("du", "dir", "dich"); all("er", "ihm", "ihn"); all("sie", "ihnen"); all("Sie", "Ihnen")
        all("wir", "uns"); all("ihr", "euch"); all("es", "es")
        all("sein", "bin", "bist", "ist", "sind", "seid", "war", "sei", "seien"); all("haben", "hast", "hat", "habt")
        all("können", "kann", "kannst", "könnt"); all("müssen", "muss", "musst", "müsst"); all("dürfen", "darf", "darfst", "dürft")
        all("wollen", "will", "willst", "wollt"); all("sollen", "soll", "sollst", "sollt"); all("möchten,mögen", "möchte", "möchtest", "möchtet")
        all("essen", "isst", "iss"); all("geben", "gibst", "gibt", "gib"); all("nehmen", "nimmst", "nimmt", "nimm"); all("lesen", "liest", "lies")
        all("sehen", "siehst", "sieht"); all("sprechen", "sprichst", "spricht"); all("helfen", "hilfst", "hilft", "hilf"); all("treffen", "triffst", "trifft")
        all("vergessen", "vergisst"); all("fahren", "fährst", "fährt"); all("schlafen", "schläfst", "schläft"); all("laufen", "läufst", "läuft")
        all("tragen", "trägst", "trägt"); all("waschen", "wäscht"); all("halten", "hält"); all("wissen", "weißt", "weiß")
    }
    private val endings = listOf("st", "est", "t", "et", "e", "en", "n", "em", "er", "es", "s")

    fun candidates(w: String, chapter: Map<String, List<String>> = emptyMap()): List<String> {
        val lw = w.lowercase()
        fun cap(s: String) = s.take(1).uppercase() + s.drop(1)
        // Object.assign({}, BASEL, lemmas): the chapter's own entry replaces the general one
        fun look(k: String) = chapter[k] ?: base[k].orEmpty()
        return buildList {
            addAll(look(w)); add(w); addAll(look(lw)); add(lw); add(cap(lw)); add(lw + "en"); add(lw + "n")
            for (s in endings) if (lw.endsWith(s) && lw.length - s.length >= 3) {
                val st = lw.dropLast(s.length)
                add(st + "en"); add(st + "n"); add(st); add(cap(st)); add(cap(st) + "e")
            }
        }.filter { it.isNotEmpty() }.distinct()
    }
}
