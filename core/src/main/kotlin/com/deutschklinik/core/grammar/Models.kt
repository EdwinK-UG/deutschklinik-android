package com.deutschklinik.core.grammar

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// The shapes `lesson-bridge.js` returns. They are both the wire format and what the screens draw.

@Serializable
data class Catalog(
    val groups: List<Group> = emptyList(),
    val exercisesByChapter: Map<String, List<ExerciseMeta>> = emptyMap(),
    val coverSVG: String? = null,
    val vcoverSVG: String? = null,
    val films: Map<String, FilmEntry> = emptyMap(),
    val speakChapters: List<Int> = emptyList(),
) {
    val chapters: Map<Int, ChapterMeta> by lazy { groups.flatMap { it.chapters }.associateBy { it.n } }
    fun exercises(n: Int): List<ExerciseMeta> = exercisesByChapter[n.toString()].orEmpty()
}

/** One row of the site's scene table `WERKSTATT`: a film, the saw workshop, … */
@Serializable
data class FilmEntry(
    val scenes: List<SceneRef> = emptyList(),
    val main: String = "",
    val icon: String = "",
    val button: String = "",
    val title: String = "",
    val text: String = "",
    val actions: List<SceneAction> = emptyList(),
    /** The chapter's film replaces its hero picture and its "Watch the video". */
    val hero: Boolean = false,
    val inline: Boolean = false,
    val audio: Boolean = false,
    /** Languages the film exists in; null = every explanation language. */
    val langs: List<String>? = null,
    /** Chapter receives lesson text & answer corrections via `k<n>-lesson|fix|-`. */
    val fix: Boolean = false,
    /** Short MP4 opening film shown before the hero animation (7 C1 chapters). */
    val opening: OpeningMeta? = null,
    /** Earlier scene button kept when the shared B2 film page wrapped an existing entry. */
    val extra: SceneAction? = null,
)
@Serializable
data class OpeningMeta(
    val poster: String = "",
    val title: String = "",
    val text: String = "",
    val seconds: Int = 0,
    val next: String? = null,
    val nextText: String? = null,
)
@Serializable data class SceneRef(val id: String, val url: String = "", val title: String = "")
@Serializable data class SceneAction(val id: String, val label: String = "", val icon: String = "")

@Serializable
data class Group(
    val title: String,
    val icon: String = "",
    val hue: Double = 0.0,
    val vocab: Boolean = false,
    val ref: Boolean = false,
    val soon: Boolean = false,
    val open: Boolean = false,
    val lv: String? = null,
    val chapters: List<ChapterMeta> = emptyList(),
) {
    val levels: List<String> get() = chapters.map { it.level }.filter { it != "Liste" }.distinct()
}

@Serializable
data class ChapterMeta(
    val n: Int,
    val displayNo: String,
    val title: String,
    val kicker: String = "",
    val level: String,
    val ready: Boolean = false,
    val vocab: Boolean = false,
    val ref: Boolean = false,
    val groupTitle: String = "",
    /** `"a1"`, `"a2"`, or `""` from `grammatik.js` `englishFilm(c)`. */
    val edition: String = "",
)

@Serializable
data class ExerciseMeta(val id: String, val title: String, val isMore: Boolean = false, val isGraded: Boolean = true)

@Serializable
data class Chapter(
    val n: Int,
    val displayNo: String = "",
    val level: String = "",
    val group: String = "",
    val title: String = "",
    val kicker: String = "",
    val intro: String = "",
    val hero: String = "",
    val isVocab: Boolean = false,
    val isRef: Boolean = false,
    val exercisePaging: Boolean = false,
    val lemmas: Map<String, List<String>> = emptyMap(),
    val heroSVG: String? = null,
    val understand: List<Block> = emptyList(),
    val examples: List<String> = emptyList(),
    val exercises: List<Exercise> = emptyList(),
    val speak: SpeakSection? = null,
    val helpTitle: String? = null,
    val helpEligible: Boolean = false,
    val helpApplied: Boolean = false,
    /** "Video ansehen" (or "Animation ansehen" for a chapter with its own `film` data). */
    val hasWatch: Boolean = false,
    val watchIsFilm: Boolean = false,
    val hasEarlierWatch: Boolean = false,
    /** Language of the page's own words for this rendering; set by the app, not by the lesson. */
    val uiLang: String = "de",
    /** An explanation language is chosen, but its translation could not be loaded. */
    val helpMissing: Boolean = false,
)

/** One explanation block. `type` says which fields are filled: grid, note, merk, cards, slots, reflist, … */
@Serializable
data class Block(
    val type: String,
    val conceptSceneSVG: String? = null,
    val title: String? = null,
    val intro: String? = null,
    val foot: String? = null,
    val note: String? = null,
    val text: String? = null,
    val pattern: String? = null,
    val hasRowLabels: Boolean? = null,
    val head: List<String>? = null,
    val hl: List<Int>? = null,
    val rows: List<List<JsonElement>>? = null,
    val lines: List<List<String>>? = null,
    val sets: List<TableSet>? = null,
    val verbs: List<VerbEntry>? = null,
    val start: String? = null,
    val end: String? = null,
    val datForms: List<String>? = null,
    val akkForms: List<String>? = null,
    val rules: Map<String, String>? = null,
    val rawHTML: String? = null,
    val sceneItems: List<SceneItem>? = null,
    val verbItems: List<List<String>>? = null,
    val q3Items: List<Q3Item>? = null,
    val cardItems: List<CardItem>? = null,
) {
    /** Table cells as text. */
    val textRows: List<List<String>>
        get() = rows.orEmpty().map { row -> row.map { c -> if (c is JsonArray) c.joinToString(" ") { it.text() } else c.text() } }

    /** `slots`: each cell is [text, role, label]. */
    val slotRows: List<List<Slot>>
        get() = rows.orEmpty().map { row ->
            row.mapNotNull { c ->
                (c as? JsonArray)?.takeIf { it.isNotEmpty() }?.let { a -> Slot(a.at(0), a.at(1), a.at(2)) }
            }
        }

    data class Slot(val text: String, val role: String, val label: String)
}

private fun JsonElement.text(): String = (this as? JsonPrimitive)?.contentOrNull.orEmpty()
private fun JsonArray.at(i: Int): String = getOrNull(i)?.text().orEmpty()

@Serializable data class CardItem(val k: String = "", val icon: String? = null, val t: String = "", val s: String? = null, val p: String? = null, val ex: String? = null, val ws: List<String> = emptyList())
@Serializable data class Q3Item(val k: String = "", val icon: String? = null, val q: String = "", val c: String = "", val t: String = "", val ex: String = "")
@Serializable data class SceneItem(val title: String = "", val example: String = "", val explain: String? = null, val svg: String = "")
@Serializable data class TableSet(val name: String = "", val rows: List<List<String>> = emptyList())
@Serializable data class VerbEntry(val infinitive: String = "", val forms: List<String> = emptyList(), val note: String? = null)
@Serializable data class SeeLink(val n: Int, val label: String = "")

@Serializable
data class SpeakSection(val title: String = "", val intro: String = "", val altLabel: String? = null, val items: List<Item> = emptyList()) {
    @Serializable data class Item(val cues: List<Cue> = emptyList(), val say: String = "", val alt: String? = null, val altLabel: String? = null)
    @Serializable data class Cue(val kind: String = "", val icon: String? = null, val text: String? = null)
}

enum class ExType { fill, choice, type, order, match, cases, select, free;
    companion object { fun of(s: String): ExType? = entries.firstOrNull { it.name == s } }
}

@Serializable
data class Exercise(
    val id: String,
    val type: String,
    val title: String = "",
    val instr: String = "",
    val isGraded: Boolean = true,
    val isMore: Boolean = false,
    val perGap: Boolean = false,
    val commas: Boolean = false,
    val apostrophe: Boolean = false,
    val strictCase: Boolean = false,
    val hasGenerator: Boolean = false,
    val flow: Boolean = false,
    val cols: Boolean = false,
    val grid: Boolean = false,
    val bank: List<String>? = null,
    val bankDone: Boolean = false,
    val frame: String? = null,
    val subject: String? = null,
    val before: Block? = null,
    val moreTip: String? = null,
    val freeVerbs: List<String>? = null,
    val freeNeedMsg: String? = null,
    val noLT: Boolean = false,
    val items: List<RawItem> = emptyList(),
    val see: List<SeeLink>? = null,
) {
    val kind: ExType? get() = ExType.of(type)
    fun parsed(raw: List<RawItem> = items): List<Item> = kind?.let { k -> raw.map { ItemParser.parse(k, it) } }.orEmpty()
}

@Serializable
data class Regenerated(val type: String, val items: List<RawItem> = emptyList())

@Serializable
data class RawItem(
    val str: String? = null,
    val sceneSVG: String? = null,
    val picSVG: String? = null,
    val q: String? = null,
    val pre: String? = null,
    val end: String? = null,
    val start: String? = null,
    val long: Boolean? = null,
    val rows: Int? = null,
    val l: String? = null,
    val r: String? = null,
    val ph: String? = null,
    val ok: List<String>? = null,
    val tiles: List<String>? = null,
    val options: List<String>? = null,
)

/** `LessonHelp`: the explanation languages, their names, and the chapter page's own words. */
@Serializable
data class HelpInfo(val langs: List<String> = emptyList(), val names: Map<String, String> = emptyMap(), val ui: Map<String, Map<String, String>> = emptyMap()) {
    fun ui(lang: String, s: String, vararg v: Any): String = fill(ui[lang]?.get(s) ?: s, v.map { it.toString() })

    companion object {
        /** %1 … %9 filled in; a missing value leaves the marker. */
        fun fill(t: String, v: List<String>): String =
            if (v.isEmpty()) t else Regex("%([1-9])").replace(t) { m -> v.getOrNull(m.groupValues[1].toInt() - 1) ?: m.value }
    }
}
