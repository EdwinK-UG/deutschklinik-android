package com.deutschklinik.app.feature.film

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import com.deutschklinik.app.net.AppJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/** Metadata for one cast member (`CAST` in `grammatik/buehne/stage.js`). Artboard is 1536 × 2048 px. */
data class CastInfo(
    val key: String,
    val id: String,
    val name: String,
    val col: Long,
    val m: Float,
    val g: Float,
    val kid: Boolean = false,
)

object SceneCastTable {
    val CAST: Map<String, CastInfo> = linkedMapOf(
        "liv" to CastInfo("liv", "c01", "Liv", 0xFFD2453BL, 1.3026f, 2016.6f, kid = true),
        "max" to CastInfo("max", "c02", "Max", 0xFFC99A2EL, 1.4584f, 2019.9f, kid = true),
        "mia" to CastInfo("mia", "c03", "Mia", 0xFFD9688FL, 1.2909f, 2016.3f, kid = true),
        "finn" to CastInfo("finn", "c04", "Finn", 0xFFC46A2BL, 1.4139f, 2019.0f, kid = true),
        "opa" to CastInfo("opa", "a01", "Opa Sepp", 0xFF7A5434L, 1.7595f, 2024.7f),
        "anton" to CastInfo("anton", "a02", "Meister Anton", 0xFF8A5A2BL, 2.1286f, 2028.8f),
        "lena" to CastInfo("lena", "a03", "Lena", 0xFF9B5FB5L, 1.9725f, 2027.2f),
        "huber" to CastInfo("huber", "a04", "Frau Huber", 0xFF4F8A52L, 1.7248f, 2024.3f),
        "berger" to CastInfo("berger", "a05", "Herr Berger", 0xFF3D4F6BL, 2.204f, 2029.4f),
        "adler" to CastInfo("adler", "a06", "Frau Adler", 0xFF3F6FA0L, 1.9531f, 2027.0f),
    )

    fun isNarrator(who: String): Boolean = who == "elisa" || who == "narrator"

    fun speakerDisplay(who: String, lang: String): Pair<String, Color> {
        CAST[who]?.let { return it.name to Color(it.col) }
        when (who) {
            "elisa", "narrator" -> return SceneUi.t(lang, "narrator") to Color(0xFF2F7D5B)
            "you" -> return SceneUi.t(lang, "you") to Color(0xFF2F7D5B)
            "lamb" -> return "Flocke" to Color(0xFF8A8A8A)
        }
        val parts = who.split('+').filter { it.isNotBlank() }
        val names = parts.map { k ->
            CAST[k]?.name ?: when (k) {
                "elisa", "narrator" -> SceneUi.t(lang, "narrator")
                "you" -> SceneUi.t(lang, "you")
                "lamb" -> "Flocke"
                else -> k
            }
        }
        val col = parts.firstOrNull()?.let { CAST[it]?.col } ?: 0xFF999999L
        return names.joinToString(" ${SceneUi.t(lang, "and")} ") to Color(col)
    }
}

/** Localized player labels verbatim from `UI` & `SUBS` in `grammatik/buehne/stage.js`. */
object SceneUi {
    private val UI: Map<String, Map<String, String>> = mapOf(
        "de" to mapOf(
            "narrator" to "Erzähler", "you" to "Du", "watch" to "▶ Zuschauen", "play" to "Mitspielen",
            "film" to "Film ansehen", "check" to "Prüfen", "right" to "Richtig!", "notyet" to "Noch nicht.",
            "nofit" to "Passt nicht.", "rightis" to "Richtig ist:", "almost" to "Fast.", "oops" to "Hoppla!",
            "wait" to "…", "done" to "Fertig! Beim ersten Versuch richtig: {s} von {n}.",
            "turn" to "Jetzt du! Tipp auf „Mitspielen“.",
            "signin" to "Melde dich mit deinem Zugang an, dann spielt die Szene mit Ton.",
            "none" to "Nicht verfügbar: diese Szene öffnet sich aus der Lektion.",
            "write" to "Schreib …", "loading" to "Lädt …", "soundOn" to "Ton an", "soundOff" to "Ton aus",
            "sound" to "Ton an/aus", "full" to "Vollbild", "prev" to "Szene zurück", "next" to "Nächste Szene",
            "pause" to "Pause", "resume" to "Weiter", "close" to "Schließen", "scene" to "Szene",
            "answer" to "Deine Antwort", "and" to "und", "seat" to "Platz", "empty" to "leer",
            "putBack" to "Zurücklegen", "end" to "Ende",
            "noFig" to "Die Figuren laden gerade nicht. Prüf deine Internetverbindung.",
            "again" to "Noch einmal versuchen", "noSound" to "Der Ton spielt gerade nicht.",
            "soundGo" to "Ton einschalten", "soundNo" to "Ohne Ton weiter",
            "subOn" to "Untertitel einblenden", "subOff" to "Untertitel ausblenden",
            "subLang" to "Sprache der Erklärungen",
        ),
        "en" to mapOf(
            "narrator" to "Narrator", "you" to "You", "watch" to "▶ Watch", "play" to "Play along",
            "film" to "Watch the film", "check" to "Check", "right" to "Correct!", "notyet" to "Not yet.",
            "nofit" to "That doesn't fit.", "rightis" to "The right answer:", "almost" to "Almost.",
            "oops" to "Oops!", "wait" to "…", "done" to "Done! Right the first time: {s} of {n}.",
            "turn" to "Your turn! Tap “Play along”.",
            "signin" to "Sign in with your access, then the scene plays with sound.",
            "none" to "Not available: this scene opens from the lesson.",
            "write" to "Write …", "loading" to "Loading …", "soundOn" to "Sound on", "soundOff" to "Sound off",
            "sound" to "Sound on/off", "full" to "Full screen", "prev" to "Previous scene", "next" to "Next scene",
            "pause" to "Pause", "resume" to "Resume", "close" to "Close", "scene" to "Scene",
            "answer" to "Your answer", "and" to "and", "seat" to "Place", "empty" to "empty",
            "putBack" to "Put back", "end" to "End",
            "noFig" to "The characters aren’t loading. Check your internet connection.",
            "again" to "Try again", "noSound" to "The sound isn’t playing right now.",
            "soundGo" to "Turn the sound on", "soundNo" to "Go on without sound",
            "subOn" to "Show subtitles", "subOff" to "Hide subtitles",
            "subLang" to "Language of the explanations",
        ),
        "sw" to mapOf(
            "narrator" to "Msimulizi", "you" to "Wewe", "watch" to "▶ Tazama", "play" to "Cheza pamoja",
            "film" to "Tazama filamu", "check" to "Kagua", "right" to "Sahihi!", "notyet" to "Bado.",
            "nofit" to "Haifai.", "rightis" to "Jibu sahihi:", "almost" to "Karibu.", "oops" to "Lo!",
            "wait" to "…", "done" to "Umemaliza! Sahihi mara ya kwanza: {s} kati ya {n}.",
            "turn" to "Sasa ni zamu yako! Bonyeza “Cheza pamoja”.",
            "signin" to "Ingia kwa akaunti yako, kisha onyesho litacheza na sauti.",
            "none" to "Haipatikani: onyesho hili linafunguliwa kutoka kwenye somo.",
            "write" to "Andika …", "loading" to "Inapakia …", "soundOn" to "Sauti imewashwa", "soundOff" to "Sauti imezimwa",
            "sound" to "Washa/zima sauti", "full" to "Skrini nzima", "prev" to "Onyesho lililopita", "next" to "Onyesho linalofuata",
            "pause" to "Sitisha", "resume" to "Endelea", "close" to "Funga", "scene" to "Onyesho",
            "answer" to "Jibu lako", "and" to "na", "seat" to "Nafasi", "empty" to "tupu",
            "putBack" to "Rudisha", "end" to "Mwisho",
            "noFig" to "Wahusika hawapakii. Angalia muunganisho wako wa intaneti.",
            "again" to "Jaribu tena", "noSound" to "Sauti haisikiki kwa sasa.",
            "soundGo" to "Washa sauti", "soundNo" to "Endelea bila sauti",
            "subOn" to "Onyesha manukuu", "subOff" to "Ficha manukuu",
            "subLang" to "Lugha ya maelezo",
        ),
        "fr" to mapOf(
            "narrator" to "Narrateur", "you" to "Toi", "watch" to "▶ Regarder", "play" to "Jouer",
            "film" to "Voir le film", "check" to "Vérifier", "right" to "Correct\u202f!", "notyet" to "Pas encore.",
            "nofit" to "Ça ne va pas.", "rightis" to "La bonne réponse\u202f:", "almost" to "Presque.",
            "oops" to "Oups\u202f!", "wait" to "…", "done" to "Terminé\u202f! Juste du premier coup\u202f: {s} sur {n}.",
            "turn" to "À toi\u202f! Appuie sur «\u202fJouer\u202f».",
            "signin" to "Connecte-toi avec ton accès, et la scène se joue avec le son.",
            "none" to "Non disponible\u202f: cette scène s’ouvre depuis la leçon.",
            "write" to "Écris …", "loading" to "Chargement …", "soundOn" to "Son activé", "soundOff" to "Son coupé",
            "sound" to "Activer/couper le son", "full" to "Plein écran", "prev" to "Scène précédente", "next" to "Scène suivante",
            "pause" to "Pause", "resume" to "Reprendre", "close" to "Fermer", "scene" to "Scène",
            "answer" to "Ta réponse", "and" to "et", "seat" to "Place", "empty" to "vide",
            "putBack" to "Remettre", "end" to "Fin",
            "noFig" to "Les personnages ne se chargent pas. Vérifie ta connexion Internet.",
            "again" to "Réessayer", "noSound" to "Le son ne se lance pas pour l’instant.",
            "soundGo" to "Activer le son", "soundNo" to "Continuer sans le son",
            "subOn" to "Afficher les sous-titres", "subOff" to "Masquer les sous-titres",
            "subLang" to "Langue des explications",
        ),
    )

    fun t(lang: String, key: String, vars: Map<String, Any?> = emptyMap()): String {
        val raw = UI[lang]?.get(key) ?: UI["de"]?.get(key) ?: key
        if (vars.isEmpty()) return raw
        return VAR_RE.replace(raw) { m -> vars[m.groupValues[1]]?.toString().orEmpty() }
    }

    private val VAR_RE = Regex("""\{(\w+)\}""")
}

/** Text markup parser & subtitle splitter matching `stage.js` (`plain`, `rich`, `subtitleParts`) and `requisiten.js` (`runs`). */
object SceneMarkup {
    private val MARK_RE = Regex("""\{([a-z]+):([^}]*)\}""")
    private val ABBREV_RE = Regex("""(^|[\s(„"])(\p{L}{1,2}|usw|bzw|etc|vgl|Nr|ca)$""")
    private val CLAUSE_RE = Regex("""[,;:–—]""")
    private val SENT_END_RE = Regex("""[!?…]""")

    data class Run(val text: String, val kind: String? = null)

    fun plain(s: String?): String = if (s.isNullOrEmpty()) "" else MARK_RE.replace(s) { it.groupValues[2] }

    fun runs(s: String?): List<Run> {
        if (s.isNullOrEmpty()) return emptyList()
        val out = ArrayList<Run>()
        var i = 0
        for (m in MARK_RE.findAll(s)) {
            if (m.range.first > i) out.add(Run(s.substring(i, m.range.first)))
            out.add(Run(m.groupValues[2], m.groupValues[1]))
            i = m.range.last + 1
        }
        if (i < s.length) out.add(Run(s.substring(i)))
        return out
    }

    /** Splits a board cell/title/chip on `" ‖ "` into main text and optional translation sub-line. */
    fun splitTranslation(s: String?): Pair<String, String?> {
        val raw = s.orEmpty()
        val idx = raw.indexOf(" ‖ ")
        return if (idx < 0) raw to null else raw.substring(0, idx) to raw.substring(idx + 3)
    }

    /** Splits a long line into subtitle parts (`stage.js:subtitleParts`), never cutting inside `{mark:...}`. */
    fun subtitleParts(text: String?, max: Int = 84): List<String> {
        val src = text.orEmpty()
        fun len(t: String) = plain(t).length
        fun pieces(str: String, cut: (Char, String) -> Boolean): List<String> {
            val out = ArrayList<String>()
            var depth = 0
            var from = 0
            for (i in str.indices) {
                val ch = str[i]
                if (ch == '{') depth++
                else if (ch == '}') depth = (depth - 1).coerceAtLeast(0)
                else if (depth == 0 && i + 1 < str.length && str[i + 1] == ' ' && cut(ch, str.substring(from, i))) {
                    val part = str.substring(from, i + 1).trim()
                    if (part.isNotEmpty()) out.add(part)
                    from = i + 2
                }
            }
            if (from <= str.length) {
                val tail = str.substring(from).trim()
                if (tail.isNotEmpty()) out.add(tail)
            }
            return out
        }
        fun fit(list: List<String>): List<String> {
            val out = ArrayList<String>()
            for (t in list) {
                val k = out.lastIndex
                if (k >= 0 && len(out[k]) + 1 + len(t) <= max) out[k] = out[k] + " " + t
                else out.add(t)
            }
            return out
        }
        val sentences = pieces(src) { ch, before ->
            SENT_END_RE.matches(ch.toString()) || (ch == '.' && !ABBREV_RE.containsMatchIn(before))
        }
        val parts = ArrayList<String>()
        for (sentence in sentences) {
            if (len(sentence) <= max) { parts.add(sentence); continue }
            for (clause in fit(pieces(sentence) { ch, _ -> CLAUSE_RE.matches(ch.toString()) })) {
                if (len(clause) <= max) parts.add(clause)
                else parts.addAll(fit(pieces(clause) { _, _ -> true }))
            }
        }
        return fit(parts)
    }

    fun annotated(
        s: String?,
        onBoard: Boolean = false,
        roomyBubble: Boolean = false,
        dark: Boolean = false,
        plainMarks: Boolean = false,
    ): AnnotatedString = buildAnnotatedString {
        for (r in runs(s)) {
            if (r.kind == null || plainMarks) {
                append(r.text)
                continue
            }
            val style = when (r.kind) {
                "v" -> if (onBoard) SpanStyle(background = Color(0xFFF4F1E6), color = Color(0xFF2F4A3F), fontWeight = FontWeight.Bold)
                else if (dark) SpanStyle(background = Color(0xFFE9E6DF), color = Color(0xFF17191E), fontWeight = FontWeight.Bold)
                else SpanStyle(background = Color(0xFF20242B), color = Color(0xFFF6F4EF), fontWeight = FontWeight.Bold)
                "t" -> SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)
                "e" -> when {
                    onBoard -> SpanStyle(background = Color(0xFFF2C94C), color = Color(0xFF2A2F3A), fontWeight = FontWeight.Bold)
                    roomyBubble -> SpanStyle(background = Color(0xFFFFE08A), color = Color(0xFF2A2F3A), fontWeight = FontWeight.Bold)
                    dark -> SpanStyle(background = Color(0xFF382A12), color = Color(0xFFF2B450), fontWeight = FontWeight.Bold)
                    else -> SpanStyle(background = Color(0xFFFCF0D9), color = Color(0xFFB8730A), fontWeight = FontWeight.Bold)
                }
                "n" -> if (!onBoard && dark) SpanStyle(background = Color(0xFF382A12), color = Color(0xFFF2B450), fontWeight = FontWeight.Bold)
                else SpanStyle(background = Color(0xFFFCF0D9), color = Color(0xFFB8730A), fontWeight = FontWeight.Bold)
                "a" -> if (!onBoard && dark) SpanStyle(background = Color(0xFF11332F), color = Color(0xFF4FD1C0), fontWeight = FontWeight.Bold)
                else SpanStyle(background = Color(0xFFDCF3EF), color = Color(0xFF0B8579), fontWeight = FontWeight.Bold)
                "d" -> if (!onBoard && dark) SpanStyle(background = Color(0xFF2A1F47), color = Color(0xFFB79BFF), fontWeight = FontWeight.Bold)
                else SpanStyle(background = Color(0xFFEFE6FD), color = Color(0xFF7C3AED), fontWeight = FontWeight.Bold)
                "g" -> if (!onBoard && dark) SpanStyle(background = Color(0xFF232C37), color = Color(0xFF9FB2C8), fontWeight = FontWeight.Bold)
                else SpanStyle(background = Color(0xFFE6EBF1), color = Color(0xFF4B5D73), fontWeight = FontWeight.Bold)
                "k" -> if (onBoard) SpanStyle(background = Color(0xFFC4B0FB), color = Color(0xFF1F1640), fontWeight = FontWeight.Bold)
                else SpanStyle(background = Color(0xFF8B5CF6), color = Color.White, fontWeight = FontWeight.Bold)
                "de" -> if (onBoard) SpanStyle(color = Color(0xFFF2C94C), fontStyle = FontStyle.Italic, fontWeight = FontWeight.SemiBold)
                else SpanStyle(color = if (dark) Color(0xFF9DBFFF) else Color(0xFF1F6FEB), fontStyle = FontStyle.Italic, fontWeight = FontWeight.SemiBold)
                else -> SpanStyle(fontWeight = FontWeight.SemiBold)
            }
            withStyle(style) { append(r.text) }
        }
    }
}

/* ---------- Scene Format v1 data structures ---------- */

data class SceneLine(val id: String, val who: String, val text: String, val seconds: Double?, val url: String?, val gloss: String? = null)

data class SceneAct(
    val name: String,
    val set: String? = null,
    val cast: List<String> = emptyList(),
    val need: List<String> = emptyList(),
    val beats: List<List<JsonObject>> = emptyList(),
)

data class StripToken(val w: String, val r: String, val id: String)

sealed interface BoardEntry {
    data object Cleared : BoardEntry
    data class Content(val title: String?, val turn: Int?, val items: List<JsonObject>) : BoardEntry
}

data class PracticeTile(val w: String, val v: Boolean = false, val who: String? = null, val c: String = "?")

data class PracticeItem(
    val kind: String,
    val part: String = "",
    val cue: String? = null,
    val ask: String? = null,
    val askPic: String? = null,
    val askIcon: String? = null,
    val q: String? = null,
    val options: List<String> = emptyList(),
    val right: Int = 0,
    val why: Map<String, String> = emptyMap(),
    val tiles: List<String> = emptyList(),
    val regieTiles: List<PracticeTile> = emptyList(),
    val roles: List<String> = emptyList(),
    val ok: List<String> = emptyList(),
    val bad: Map<String, String> = emptyMap(),
    val chips: List<String> = emptyList(),
    val pre: String? = null,
    val end: String? = null,
    val slots: Int? = null,
    val seats: List<String>? = null,
    val verbSeat: Int? = null,
    val first: Int? = null,
    val want: List<String> = emptyList(),
    val hint: String? = null,
    val thing: String? = null,
    val sign: String? = null,
    val pic: String? = null,
    val icon: String? = null,
    val think: Boolean = false,
    val react: List<String> = emptyList(),
    val stageStart: List<JsonObject> = emptyList(),
    val stageRight: List<JsonObject> = emptyList(),
    val stageMiss: Map<String, List<JsonObject>> = emptyMap(),
)

data class PracticePartStage(val start: List<JsonObject> = emptyList(), val intro: String? = null, val thingAt: JsonObject? = null)
data class PracticeRightStage(val laugh: List<String> = emptyList(), val say: List<String> = emptyList(), val hop: String? = null, val bubble: String? = null, val hold: Double? = null)
data class PracticeMissStage(val who: String = "", val say: List<String> = emptyList())
data class PracticeActStage(val wrong: String? = null, val oops: String? = null, val camBack: Double? = null, val home: Map<String, Double> = emptyMap())

data class PracticeStage(
    val cast: List<String> = emptyList(),
    val start: List<JsonObject> = emptyList(),
    val end: List<JsonObject> = emptyList(),
    val askWho: String? = null,
    val askFrame: Boolean? = null,
    val parts: Map<String, PracticePartStage> = emptyMap(),
    val right: Map<String, PracticeRightStage> = emptyMap(),
    val miss: Map<String, PracticeMissStage> = emptyMap(),
    val act: PracticeActStage? = null,
    val afterMiss: Double? = null,
)

data class SceneData(
    val tag: String,
    val title: String?,
    val startTitle: String?,
    val startText: String?,
    val filmSet: String?,
    val filmStart: List<JsonObject>,
    val camStart: Float?,
    val setStart: JsonObject,
    val acts: List<SceneAct>,
    val lines: Map<String, SceneLine>,
    val glosses: Map<String, String>,
    val timing: Map<String, List<Pair<Float, Float>>>,
    val strips: Map<String, List<StripToken>>,
    val boards: Map<String, BoardEntry>,
    val signs: Map<String, String>,
    val cards: Map<String, String>,
    val wheels: Map<String, List<String>>,
    val lamps: List<List<String>>,
    val animals: Map<String, String>,
    val things: JsonObject,
    val sounds: Map<String, String>,
    val clips: Map<String, String>,
    val clipUrls: Map<String, String>,
    val visualCues: Map<String, String>,
    val visualTexts: Map<String, JsonElement>,
    val parts: Map<String, String>,
    val why: Map<String, String>,
    val names: Map<String, Map<String, String>>,
    val practice: List<PracticeItem>,
    val practiceStage: PracticeStage,
    val rawDataJson: String,
)

/** Piecewise-linear timing curve (`stage.js:said`) mapping recording time fraction `k` to text fraction. */
fun saidProgress(timing: Map<String, List<Pair<Float, Float>>>, lineId: String, k: Float): Float {
    val pts = timing[lineId]
    if (pts.isNullOrEmpty()) return k.coerceIn(0f, 1f)
    var x0 = 0f
    var k0 = 0f
    for ((x, t) in pts) {
        if (k <= t) return (x0 + (x - x0) * (k - k0) / maxOf(1e-6f, t - k0)).coerceIn(0f, 1f)
        x0 = x; k0 = t
    }
    return (x0 + (1f - x0) * (k - k0) / maxOf(1e-6f, 1f - k0)).coerceIn(0f, 1f)
}

/** Resolves the cue tag for a film + language (`szene.js:TAG`). */
fun sceneTagFor(desc: FilmDescriptor, lang: String): String =
    desc.sceneTag ?: "${desc.base}${if (lang == "de") "" else "-$lang"}-long"

/** Parses `/film-audio` cues for [tag] into a typed [SceneData], or null if no lines match. */
fun parseSceneCues(tag: String, cues: Map<String, AudioCue>): SceneData? {
    val lines = LinkedHashMap<String, SceneLine>()
    val clipUrls = LinkedHashMap<String, String>()
    var dataJsonRaw: String? = null
    for ((cid, cue) in cues) {
        val parts = cid.split('|')
        if (parts.size < 3 || parts[0] != tag) continue
        val id = parts[1]
        val who = parts[2]
        if (id == "data") {
            if (!cue.say.isNullOrBlank()) dataJsonRaw = cue.say
        } else if (id.startsWith("clip:")) {
            if (!cue.url.isNullOrBlank()) clipUrls[id.removePrefix("clip:")] = cue.url
        } else if (cue.say != null) {
            val playableUrl = cue.url?.takeIf { (cue.seconds ?: 0.0) > 0.2 }
            lines[id] = SceneLine(id = id, who = who, text = cue.say, seconds = cue.seconds, url = playableUrl)
        }
    }
    if (lines.isEmpty() && dataJsonRaw == null) return null
    val root = (dataJsonRaw?.let { runCatching { AppJson.parseToJsonElement(it) as? JsonObject }.getOrNull() }) ?: JsonObject(emptyMap())

    // Merge optional inline glosses/lines from data JSON
    val glosses = root.strMap("glosses")
    (root["lines"] as? JsonObject)?.forEach { (id, el) ->
        val o = el as? JsonObject ?: return@forEach
        val prev = lines[id]
        val gloss = o.str("gloss") ?: o.str("en") ?: glosses[id]
        if (prev != null) lines[id] = prev.copy(gloss = gloss ?: prev.gloss)
        else lines[id] = SceneLine(id, o.str("who").orEmpty(), o.str("text").orEmpty(), o.dbl("seconds"), o.str("url"), gloss)
    }
    for ((id, ln) in lines) {
        if (ln.gloss == null && glosses.containsKey(id)) lines[id] = ln.copy(gloss = glosses[id])
    }

    val startObj = root["start"] as? JsonObject
    val acts = (root["acts"] as? JsonArray)?.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val beats = (o["beats"] as? JsonArray)?.map { bEl ->
            (bEl as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
        } ?: emptyList()
        SceneAct(
            name = o.str("name").orEmpty(),
            set = o.str("set"),
            cast = o.strList("cast"),
            need = o.strList("need"),
            beats = beats,
        )
    } ?: emptyList()

    val timing = LinkedHashMap<String, List<Pair<Float, Float>>>()
    (root["timing"] as? JsonObject)?.forEach { (k, el) ->
        val pairs = (el as? JsonArray)?.mapNotNull { pEl ->
            val a = pEl as? JsonArray ?: return@mapNotNull null
            val x = (a.getOrNull(0) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: return@mapNotNull null
            val t = (a.getOrNull(1) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: return@mapNotNull null
            x to t
        }
        if (!pairs.isNullOrEmpty()) timing[k] = pairs
    }

    val strips = LinkedHashMap<String, List<StripToken>>()
    (root["strips"] as? JsonObject)?.forEach { (k, el) ->
        val toks = (el as? JsonArray)?.mapNotNull { tEl ->
            val a = tEl as? JsonArray ?: return@mapNotNull null
            val w = (a.getOrNull(0) as? JsonPrimitive)?.content ?: return@mapNotNull null
            val r = (a.getOrNull(1) as? JsonPrimitive)?.content ?: "x"
            val id = (a.getOrNull(2) as? JsonPrimitive)?.content ?: w
            StripToken(w, r, id)
        }
        if (toks != null) strips[k] = toks
    }

    val boards = LinkedHashMap<String, BoardEntry>()
    (root["boards"] as? JsonObject)?.forEach { (k, el) ->
        if (el is JsonNull) boards[k] = BoardEntry.Cleared
        else if (el is JsonObject) {
            boards[k] = BoardEntry.Content(
                title = el.str("title"),
                turn = el.intVal("turn"),
                items = (el["items"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList(),
            )
        }
    }

    val wheels = LinkedHashMap<String, List<String>>()
    (root["wheels"] as? JsonObject)?.forEach { (k, el) ->
        (el as? JsonArray)?.let { a -> wheels[k] = a.mapNotNull { (it as? JsonPrimitive)?.content } }
    }

    val lamps = (root["lamps"] as? JsonArray)?.mapNotNull { el ->
        (el as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }
    } ?: emptyList()

    val visualTexts = LinkedHashMap<String, JsonElement>()
    (root["visualTexts"] as? JsonObject)?.forEach { (k, v) -> visualTexts[k] = v }

    val names = LinkedHashMap<String, Map<String, String>>()
    (root["names"] as? JsonObject)?.forEach { (k, el) -> (el as? JsonObject)?.let { names[k] = it.strMapSelf() } }

    val practice = (root["practice"] as? JsonArray)?.mapNotNull { parsePracticeItem(it as? JsonObject) } ?: emptyList()
    val practiceStage = parsePracticeStage(root["practiceStage"] as? JsonObject)

    return SceneData(
        tag = tag,
        title = root.str("title"),
        startTitle = startObj?.str("title"),
        startText = startObj?.str("text"),
        filmSet = root.str("filmSet"),
        filmStart = (root["filmStart"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList(),
        camStart = root.dbl("camStart")?.toFloat(),
        setStart = (root["setStart"] as? JsonObject) ?: JsonObject(emptyMap()),
        acts = acts,
        lines = lines,
        glosses = glosses,
        timing = timing,
        strips = strips,
        boards = boards,
        signs = root.strMap("signs"),
        cards = root.strMap("cards"),
        wheels = wheels,
        lamps = lamps,
        animals = root.strMap("animals"),
        things = (root["things"] as? JsonObject) ?: JsonObject(emptyMap()),
        sounds = root.strMap("sounds"),
        clips = root.strMap("clips"),
        clipUrls = clipUrls,
        visualCues = root.strMap("visualCues"),
        visualTexts = visualTexts,
        parts = root.strMap("parts"),
        why = root.strMap("why"),
        names = names,
        practice = practice,
        practiceStage = practiceStage,
        rawDataJson = dataJsonRaw ?: "{}",
    )
}

private fun parsePracticeItem(o: JsonObject?): PracticeItem? {
    if (o == null) return null
    val kind = o.str("kind") ?: return null
    val tilesArr = o["tiles"] as? JsonArray
    val tiles = ArrayList<String>()
    val regieTiles = ArrayList<PracticeTile>()
    tilesArr?.forEach { el ->
        when (el) {
            is JsonPrimitive -> tiles.add(el.content)
            is JsonObject -> {
                val w = el.str("w").orEmpty()
                tiles.add(w)
                regieTiles.add(PracticeTile(w = w, v = el.bool("v") == true, who = el.str("who"), c = el.str("c") ?: "?"))
            }
            else -> {}
        }
    }
    val stageObj = o["stage"] as? JsonObject
    val missMap = LinkedHashMap<String, List<JsonObject>>()
    (stageObj?.get("miss") as? JsonObject)?.forEach { (k, el) ->
        (el as? JsonArray)?.let { arr -> missMap[k] = arr.mapNotNull { it as? JsonObject } }
    }
    val react = when (val r = o["react"]) {
        is JsonPrimitive -> listOf(r.content)
        is JsonArray -> r.mapNotNull { (it as? JsonPrimitive)?.content }
        else -> emptyList()
    }
    val seats = (o["seats"] as? JsonArray)?.map { (it as? JsonPrimitive)?.content.orEmpty() }
    return PracticeItem(
        kind = kind,
        part = o.str("part").orEmpty(),
        cue = o.str("cue"),
        ask = o.str("ask"),
        askPic = o.str("askPic"),
        askIcon = o.str("askIcon"),
        q = o.str("q"),
        options = o.strList("options"),
        right = o.intVal("right") ?: 0,
        why = o.strMap("why"),
        tiles = tiles,
        regieTiles = regieTiles,
        roles = o.strList("roles"),
        ok = o.strList("ok"),
        bad = o.strMap("bad"),
        chips = o.strList("chips"),
        pre = o.str("pre"),
        end = o.str("end"),
        slots = o.intVal("slots"),
        seats = seats,
        verbSeat = o.intVal("verbSeat"),
        first = o.intVal("first"),
        want = o.strList("want"),
        hint = o.str("hint"),
        thing = o.str("thing"),
        sign = o.str("sign"),
        pic = o.str("pic"),
        icon = o.str("icon"),
        think = o.bool("think") == true,
        react = react,
        stageStart = (stageObj?.get("start") as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList(),
        stageRight = (stageObj?.get("right") as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList(),
        stageMiss = missMap,
    )
}

private fun parsePracticeStage(o: JsonObject?): PracticeStage {
    if (o == null) return PracticeStage()
    val askObj = o["ask"] as? JsonObject
    val parts = LinkedHashMap<String, PracticePartStage>()
    (o["parts"] as? JsonObject)?.forEach { (k, el) ->
        val p = el as? JsonObject ?: return@forEach
        parts[k] = PracticePartStage(
            start = (p["start"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList(),
            intro = p.str("intro"),
            thingAt = p["thingAt"] as? JsonObject,
        )
    }
    val right = LinkedHashMap<String, PracticeRightStage>()
    (o["right"] as? JsonObject)?.forEach { (k, el) ->
        val r = el as? JsonObject ?: return@forEach
        right[k] = PracticeRightStage(
            laugh = r.strList("laugh"),
            say = r.strList("say"),
            hop = r.str("hop"),
            bubble = when (val b = r["bubble"]) {
                is JsonPrimitive -> if (b.booleanOrNull == true) "say" else b.content.takeIf { it != "false" }
                else -> null
            },
            hold = r.dbl("hold"),
        )
    }
    val miss = LinkedHashMap<String, PracticeMissStage>()
    (o["miss"] as? JsonObject)?.forEach { (k, el) ->
        val m = el as? JsonObject ?: return@forEach
        miss[k] = PracticeMissStage(who = m.str("who").orEmpty(), say = m.strList("say"))
    }
    val actObj = o["act"] as? JsonObject
    val act = actObj?.let { a ->
        val home = LinkedHashMap<String, Double>()
        (a["home"] as? JsonObject)?.forEach { (k, v) -> (v as? JsonPrimitive)?.doubleOrNull?.let { home[k] = it } }
        PracticeActStage(wrong = a.str("wrong"), oops = a.str("oops"), camBack = a.dbl("camBack"), home = home)
    }
    return PracticeStage(
        cast = o.strList("cast"),
        start = (o["start"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList(),
        end = (o["end"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList(),
        askWho = askObj?.str("who"),
        askFrame = askObj?.bool("frame"),
        parts = parts,
        right = right,
        miss = miss,
        act = act,
        afterMiss = o.dbl("afterMiss"),
    )
}

/** Exact grading and diagnosis math from `grammatik/buehne/practice.js` & `szene.js`. */
object ScenePracticeMath {
    private val QUOTES_RE = Regex("""[„“"«»]""")
    private val WS_RE = Regex("""\s+""")
    private val END_PUNCT_RE = Regex("""\s*([.!?,])\s*$""")
    private val GERMAN_QUOTE_RE = Regex("""„([^“]*)“""")
    private val LEADING_PAREN_RE = Regex("""^\([^)]*\)\s*""")
    private val ENDS_PUNCT_RE = Regex("""[.!?]$""")

    data class OrderDiagnosis(val key: String, val anim: String, val at: Int = 0)

    fun norm(s: String): String = SceneMarkup.plain(s)
        .replace(QUOTES_RE, "")
        .replace(WS_RE, " ")
        .replace(END_PUNCT_RE, "")
        .trim()

    fun fold(s: String): String = norm(s).lowercase()

    /** Case-sensitive check for `type` items (`practice.js:119`). */
    fun isTypeRight(input: String, okList: List<String>): Boolean {
        val said = norm(input)
        return okList.any { norm(it) == said }
    }

    /** True when only capitalization differs (`practice.js:123` -> `why("caps")`). */
    fun isTypeCapsOnly(input: String, okList: List<String>): Boolean =
        !isTypeRight(input, okList) && okList.any { fold(it) == fold(input) }

    fun diagnoseOrder(item: PracticeItem, order: List<Int>): OrderDiagnosis {
        val roles = order.map { item.roles.getOrElse(it) { "x" } }
        val n = roles.size
        val vWant = item.verbSeat ?: if (item.q == "yn") 0 else 1
        val iv = roles.indexOf("v")
        val it = roles.lastIndexOf("t")
        if (it >= 0 && it != n - 1) return OrderDiagnosis("t_end", "slip")
        if (iv >= 0 && iv != vWant) return OrderDiagnosis(if (vWant == 0) "v_1" else "v_2", "stall", iv)
        if (item.first != null && order.firstOrNull() != item.first && vWant == 1) return OrderDiagnosis("first", "mark", 0)
        return OrderDiagnosis("mid", "mark", (n - 2).coerceIn(0, 2))
    }

    /** Finds the seat index of tile [tileIdx] in [targetSentence] (`practice.js:locate`). */
    fun locateTile(tiles: List<String>, targetSentence: String, tileIdx: Int): Int {
        var rest = norm(targetSentence)
        val left = tiles.indices.toMutableList()
        val order = ArrayList<Int>()
        while (rest.isNotEmpty() && left.isNotEmpty()) {
            val k = left.firstOrNull { j -> ("$rest ").startsWith("${norm(tiles[j])} ") } ?: break
            order.add(k)
            left.remove(k)
            rest = rest.drop(norm(tiles[k]).length).trim()
        }
        return order.indexOf(tileIdx)
    }

    fun gapsOf(q: String, option: String): List<String> {
        val ws = option.split(" … ")
        val parts = q.split("___")
        return if (parts.size > 2 && ws.size > 1) ws else listOf(option)
    }

    fun filled(q: String, option: String): String {
        val ws = gapsOf(q, option)
        var i = 0
        return Regex("___").replace(q) { ws[(i++).coerceAtMost(ws.lastIndex)] }
    }

    fun shownSentence(said: String, end: String?, item: PracticeItem, pick: String? = null): String {
        val qs = if (item.kind == "choice" && !item.q.isNullOrEmpty()) GERMAN_QUOTE_RE.findAll(item.q).map { it.groupValues[1] }.toList() else emptyList()
        if (qs.isNotEmpty() && pick != null) {
            val idx = qs.indexOfFirst { it.contains("___") }
            val saidQs = GERMAN_QUOTE_RE.findAll(said).map { it.groupValues[1] }.toList()
            val s = (if (idx < 0) pick else saidQs.getOrNull(idx) ?: said).trim()
            return if (ENDS_PUNCT_RE.containsMatchIn(s)) s else s + (if (idx < 0) end.orEmpty() else end ?: ".")
        }
        val m = GERMAN_QUOTE_RE.find(said)
        val s = (m?.groupValues?.get(1) ?: said.replace(LEADING_PAREN_RE, "")).trim()
        return if (ENDS_PUNCT_RE.containsMatchIn(s)) s else s + (end ?: ".")
    }

    fun seatsOf(item: PracticeItem): List<String>? =
        item.seats ?: if (item.slots != null && item.slots < item.tiles.size) emptyList() else null
}

/* ---------- Small JsonObject helpers shared across film files ---------- */

internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
internal fun JsonObject.intVal(key: String): Int? = (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }
internal fun JsonObject.dbl(key: String): Double? = (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.intOrNull?.toDouble() }
internal fun JsonObject.flt(key: String): Float? = dbl(key)?.toFloat()
internal fun JsonObject.strList(key: String): List<String> = (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList()
internal fun JsonObject.strMap(key: String): Map<String, String> = (this[key] as? JsonObject)?.strMapSelf() ?: emptyMap()
internal fun JsonObject.strMapSelf(): Map<String, String> = LinkedHashMap<String, String>(size).apply {
    for ((k, v) in this@strMapSelf) (v as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.let { put(k, it) }
}
