package com.deutschklinik.app.feature.dictionary

import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.net.Http
import com.deutschklinik.app.net.HttpError
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.core.JsRegex
import com.deutschklinik.core.dictionary.DefinitionParser
import com.deutschklinik.core.dictionary.Headword
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import java.util.Locale

/** [file] is set when the picture was generated just now and exists only on this device's cache. */
data class WordPicture(val kind: Kind, val url: String, val caption: String = "", val link: String = "", val file: File? = null) {
    enum class Kind { Own, Ai, Photo }
}

/**
 * Pictures for words, in the website's order: Deutschklinik's own, the shared AI picture, then a photo from
 * Wikipedia or Wikimedia Commons (`loadImg()`, `findImgs()`, `index.html:1013-1127`).
 */
class PictureStore(private val http: Http, private val cache: File) {
    private var own: Map<String, String>? = null
    private var ownAt = 0L
    private val photos = HashMap<String, List<WordPicture>>()
    private val english = HashMap<String, String?>()

    private fun url(base: String, vararg q: Pair<String, String>) = base.toHttpUrl().newBuilder().apply { q.forEach { (k, v) -> addQueryParameter(k, v) } }.build().toString()
    private suspend fun json(url: String): JsonObject? = withTimeoutOrNull(7000) { attempt { AppJson.parseToJsonElement(http.getText(url)) as? JsonObject }.getOrNull() }

    private suspend fun ownPictures(): Map<String, String> {
        own?.let { if (System.currentTimeMillis() - ownAt < 3_600_000) return it }
        val j = json("${AppConfig.MEDIA}/pics/index.json")?.get("pictures") as? JsonObject ?: return own.orEmpty()
        return j.mapNotNull { (k, v) -> text(v)?.let { k to it } }.toMap().also { own = it; ownAt = System.currentTimeMillis() }
    }

    /** The picture shown first, or null when only photos can help. */
    suspend fun first(e: Headword): WordPicture? {
        ownPictures()[e.word]?.let { return WordPicture(WordPicture.Kind.Own, "${AppConfig.MEDIA}/$it") }
        return shared(e)
    }

    /** The AI picture everyone sees, if one exists. The address answers 404 when there is none. */
    suspend fun shared(e: Headword): WordPicture? {
        val u = url("${AppConfig.WORKER}/pic", "w" to e.plain, "pos" to e.posLabel, "seed" to "latest")
        val ok = withTimeoutOrNull(6000) { attempt { http.get(u) }.getOrNull() }?.let { (it.headers["Content-Type"] ?: "").startsWith("image/") } == true
        return if (ok) WordPicture(WordPicture.Kind.Ai, u) else null
    }

    /** Generates a new shared picture; needs an account, counts against its daily allowance (`freeShow(…, true)`). */
    suspend fun generate(e: Headword, html: String, token: String): WordPicture {
        val seed = (1..999_998).random().toString()
        val first = html.split("""<span class="sn">2</span>""")[0]
        val u = url(
            "${AppConfig.WORKER}/img", "w" to e.plain, "pos" to e.posLabel, "en" to (withTimeoutOrNull(2500) { enWord(e.plain) }.orEmpty()),
            "def" to DefinitionParser.gloss(html).replace(Regex("[⟨⟩]"), "").take(300), "ex" to DefinitionParser.examples(first, 1).firstOrNull().orEmpty().take(180), "seed" to seed,
        )
        val r = http.get(u, mapOf("Authorization" to "Bearer $token"))
        if (!(r.headers["Content-Type"] ?: "").startsWith("image/")) throw HttpError(502, "no picture")
        return withContext(Dispatchers.IO) {
            cache.mkdirs(); cache.listFiles()?.sortedByDescending { it.lastModified() }?.drop(30)?.forEach { it.delete() }
            WordPicture(WordPicture.Kind.Ai, u, file = File(cache, "$seed.img").apply { writeBytes(r.body) })
        }
    }

    suspend fun photosFor(e: Headword): List<WordPicture> {
        photos[e.word]?.let { return it }
        val found = withTimeoutOrNull(12_000) { find(e) }.orEmpty()
        if (found.isNotEmpty()) photos[e.word] = found
        return found
    }

    private suspend fun find(e: Headword): List<WordPicture> {
        val w = e.plain
        val colour = e.pos == "adj" && e.topic == "farben"
        // Ideas and actions need a drawn scene, not a loosely matching photograph.
        if (!colour && (e.pos == "v" || e.pos == "adj" || e.pos == "Partizip" || e.pos == "n" && (e.topic in ABSTRACT || ABSTRACT_END.containsMatchIn(w)))) return emptyList()
        val out = LinkedHashMap<String, WordPicture>()
        fun add(l: List<WordPicture>) = l.forEach { if (it.url !in out) out[it.url] = it }
        val en = enWord(w)
        val plan: List<suspend () -> List<WordPicture>> = if (colour) listOfNotNull(
            en?.let { { wikiEn("$it (color)") } }, en?.let { { wikiEn(it) } }, en?.let { { commons("$it colour", false) } },
        ) else listOfNotNull(
            { wikiDe(w) }, en?.let { { wikiEn(it) } }, en?.let { { commons(it, true) } }, { commons(w, true) }, en?.let { { stock(it) } },
        )
        for (step in plan) { add(step()); if (out.size >= 6) break }
        return out.values.take(8)
    }

    private fun text(e: JsonElement?): String? = (e as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun number(e: JsonElement?): Int = (e as? JsonPrimitive)?.intOrNull ?: 0
    private fun shape(w: Int, h: Int) = w >= 260 && h >= 180 && w.toDouble() / h in .55..2.1
    private fun pages(j: JsonObject?): List<JsonObject> = ((j?.get("query") as? JsonObject)?.get("pages") as? JsonObject)?.values?.mapNotNull { it as? JsonObject }?.sortedBy { number(it["index"]) }.orEmpty()

    /** The English translation the German Wiktionary lists most often (`enWord()`). */
    private suspend fun enWord(w: String): String? {
        if (english.containsKey(w)) return english[w]
        val j = json(url("https://de.wiktionary.org/w/api.php", "action" to "parse", "prop" to "wikitext", "format" to "json", "page" to w))
        val t = text(((j?.get("parse") as? JsonObject)?.get("wikitext") as? JsonObject)?.get("*"))
        return bestEnglish(t.orEmpty()).also { if (j != null) english[w] = it }
    }

    private fun article(p: JsonObject, host: String): WordPicture? {
        val thumb = p["thumbnail"] as? JsonObject ?: return null
        val title = text(p["title"]) ?: return null
        if ((p["pageprops"] as? JsonObject)?.containsKey("disambiguation") == true || !shape(number(thumb["width"]), number(thumb["height"]))) return null
        val link = "https://$host/wiki".toHttpUrl().newBuilder().addPathSegment(title.replace(' ', '_')).build().toString()
        return WordPicture(WordPicture.Kind.Photo, text(thumb["source"]) ?: return null, "Wikipedia · $title", link)
    }

    private suspend fun wikiDe(q: String): List<WordPicture> = pages(
        json(url("https://de.wikipedia.org/w/api.php", "action" to "query", "format" to "json", "generator" to "search", "gsrlimit" to "3", "prop" to "pageimages|pageprops", "piprop" to "thumbnail", "pithumbsize" to "480", "gsrsearch" to q))
    ).filter { text(it["title"])?.lowercase(Locale.GERMAN) == q.lowercase(Locale.GERMAN) }.mapNotNull { article(it, "de.wikipedia.org") }.take(2)

    private suspend fun wikiEn(t: String): List<WordPicture> = pages(
        json(url("https://en.wikipedia.org/w/api.php", "action" to "query", "format" to "json", "redirects" to "1", "prop" to "pageimages|pageprops", "piprop" to "thumbnail", "pithumbsize" to "480", "titles" to t.replaceFirstChar { it.uppercase(Locale.ROOT) }))
    ).take(1).mapNotNull { article(it, "en.wikipedia.org") }

    private suspend fun commons(q: String, strict: Boolean): List<WordPicture> {
        val j = json(url("https://commons.wikimedia.org/w/api.php", "action" to "query", "format" to "json", "generator" to "search", "gsrnamespace" to "6", "gsrlimit" to "20", "prop" to "imageinfo", "iiprop" to "url|size|mime", "iiurlwidth" to "480", "gsrsearch" to "$q filetype:bitmap"))
        val keys = q.lowercase(Locale.ROOT).split(' ').filter { it.length >= 3 && it != "the" && it != "and" }.map { it.take(5).replace(Regex("[^a-z]"), "") }.map { Regex("(?:^|[^a-z])$it", RegexOption.IGNORE_CASE) }
        val series = HashMap<String, Int>()
        return pages(j).filter { p ->
            val t = text(p["title"]).orEmpty().removePrefix("File:").replace('_', ' ')
            keys.isEmpty() || if (strict) keys.all { it.containsMatchIn(t) } else keys.any { it.containsMatchIn(t) }
        }.mapNotNull { p ->
            val i = (p["imageinfo"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@mapNotNull null
            if (!Regex("jpeg|png|webp").containsMatchIn(text(i["mime"]).orEmpty()) || !shape(number(i["width"]), number(i["height"]))) return@mapNotNull null
            // At most two pictures of one numbered series.
            val stem = text(p["title"]).orEmpty().replace(Regex("""[\s_()-]*\d+[\s_)]*(?=\.\w+$)"""), "").replace(Regex("""\.\w+$"""), "").lowercase(Locale.ROOT)
            series[stem] = (series[stem] ?: 0) + 1
            if (series[stem]!! > 2) return@mapNotNull null
            WordPicture(WordPicture.Kind.Photo, text(i["thumburl"]) ?: text(i["url"]) ?: return@mapNotNull null, "Wikimedia Commons", text(i["descriptionurl"]).orEmpty())
        }
    }

    private suspend fun stock(q: String): List<WordPicture> = withTimeoutOrNull(8000) {
        attempt { AppJson.parseToJsonElement(http.getText(url("${AppConfig.WORKER}/photos", "v" to "2", "q" to q))) as? JsonArray }.getOrNull()
    }?.mapNotNull { it as? JsonObject }?.mapNotNull { o -> text(o["src"])?.takeIf { it.startsWith("https://") }?.let { WordPicture(WordPicture.Kind.Photo, it, text(o["cap"]).orEmpty(), text(o["url"]).orEmpty()) } }.orEmpty()

    companion object {
        private val ABSTRACT = setOf("abstrakt", "gefuehle", "denken", "charakter", "beziehung")
        private val ABSTRACT_END = Regex("(heit|keit|ismus|schaft|tum|nis|tät|anz|enz)$")
        private val EN_LINE = JsRegex.of("""^\*\s*\{\{en\}\}""")
        private val EN_GROUP = Regex("""(?:\{\{Ü\|en\|[^}]*\}\}[ \t]*)+""")
        private val EN_WORD = Regex("""\{\{Ü\|en\|([^}|]+)""")
        private val GENDER = Regex("""\b(female|male|feminine|masculine|woman's|man's)\b""", RegexOption.IGNORE_CASE)
        private val VAGUE = Regex("^(person|someone|somebody|something|thing|one|people)$", RegexOption.IGNORE_CASE)

        fun bestEnglish(wikitext: String): String? {
            val all = wikitext.lines().filter { EN_LINE.containsMatchIn(it) }.flatMap { line ->
                EN_GROUP.findAll(line).map { g ->
                    EN_WORD.findAll(g.value).joinToString(" ") { it.groupValues[1].replace("[[", "").replace("]]", "").trim() }.replace(GENDER, "").replace(Regex("\\s+"), " ").trim()
                }
            }.filter { it.isNotEmpty() && !VAGUE.matches(it) }
            val n = all.groupingBy { it }.eachCount()
            return all.distinct().maxByOrNull { n.getValue(it) }
        }
    }
}
