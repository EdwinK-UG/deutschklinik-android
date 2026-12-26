package com.deutschklinik.app.feature.film

import com.deutschklinik.app.AppGraph
import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.net.HttpError
import com.deutschklinik.app.net.arr
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.net.bool
import com.deutschklinik.app.net.long
import com.deutschklinik.app.net.obj
import com.deutschklinik.app.net.text
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.core.account.ServerRefused
import com.deutschklinik.core.grammar.Catalog
import com.deutschklinik.core.grammar.Chapter
import com.deutschklinik.core.grammar.ChapterMeta
import com.deutschklinik.core.grammar.FilmEntry
import com.deutschklinik.core.grammar.OpeningMeta
import com.dokar.quickjs.QuickJs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

enum class FilmKind { A1, A2, SharedB2, OwnPage }

/** Runtime-discovered descriptor for one chapter's film. Never hardcoded per chapter. */
@Serializable
data class FilmDescriptor(
    val chapter: Int,
    val kind: FilmKind,
    val edition: String = "",
    val base: String,
    val sceneTag: String? = null,
    val set: String = "",
    val sets: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    val title: String = "",
    val story: String = "",
    val langs: List<String> = listOf("en"),
    val cases: Boolean = false,
    val minW: Double = 4.3,
    val roomy: Boolean = false,
    val art: Boolean = false,
    val details: Boolean = false,
    val z0: Double? = null,
    val edge: Double? = null,
    val corner: Boolean = false,
    val clothes: List<String> = emptyList(),
    val sprites: List<String> = emptyList(),
    val world: String? = null,
    val chapterNo: Int = chapter,
    val rounds: Int = 0,
    val feedbackScene: String? = null,
    val feedbackAnimation: String? = null,
    val keepTrying: Boolean = false,
    val opening: OpeningMeta? = null,
    val rawFilmJson: String? = null,
)

data class ArchivedFilmOption(
    val id: String,
    val label: String,
    val lang: String? = null,
    val isWatch: Boolean = false,
    val slug: String? = null,
)

@Serializable
data class AudioCue(val id: String, val url: String? = null, val seconds: Double? = null, val say: String? = null)

/**
 * Dynamic film discovery & cue loader. Reads film catalogues (`a1/catalog.js`, `a2/catalog.js`, `filme/filme.js`,
 * and per-film `grammatik/<slug>/main.js`) from the live site at runtime and caches them atomically on disk, so
 * newly published films appear without an app update.
 */
class FilmCatalogStore(private val g: AppGraph) {
    private val metaLock = Mutex()
    private val audioLock = Mutex()

    private var a1Catalog: JsonObject? = null
    private var a2Catalog: JsonObject? = null
    private var sharedB2Catalog: JsonObject? = null
    private val pageCache = HashMap<String, JsonObject>()
    private val audioCache = HashMap<String, Pair<Long, Map<String, AudioCue>>>()

    init {
        g.account.onChange.add { audioCache.clear() }
    }

    /** Clears in-memory film metadata caches (e.g. after a catalogue refresh). */
    fun clearMetaCache() {
        a1Catalog = null; a2Catalog = null; sharedB2Catalog = null; pageCache.clear()
    }

    /** Whether chapter [n] has a hero film according to [catalog] (never includes 3D or *Im Dorf*). */
    fun hasHeroFilm(n: Int, catalog: Catalog? = g.grammar.catalog): Boolean {
        val m = catalog?.chapters?.get(n)
        if (m != null && m.edition.isNotEmpty()) return true
        val entry = catalog?.films?.get(n.toString()) ?: return false
        if (!entry.hero) return false
        val primary = primaryScene(entry)
        return primary == null || primary.id !in EXCLUDED_SCENES
    }

    /** Resolves the live film descriptor for chapter [n], or null when the chapter has no film. */
    suspend fun filmFor(n: Int, catalog: Catalog? = g.grammar.catalog): FilmDescriptor? {
        val cat = catalog ?: return null
        val m = cat.chapters[n]
        val entry = cat.films[n.toString()]

        if (m != null && m.edition == "a1") {
            val map = loadCatalogScript("a1", "grammatik/a1/catalog.js", "A1_FILMS") ?: return null
            val row = map.obj(n.toString()) ?: return null
            return FilmDescriptor(
                chapter = n,
                kind = FilmKind.A1,
                edition = "a1",
                base = row.text("scene") ?: "k$n",
                sceneTag = row.text("tag"),
                set = "a1",
                cast = row.strList("cast"),
                title = row.text("title") ?: m.title,
                langs = listOf("en"),
                minW = row.dbl("minW") ?: 5.2,
                sprites = listOf("mia"),
                world = row.text("world"),
                chapterNo = row.long("chapter")?.toInt() ?: n,
                rounds = row.long("rounds")?.toInt() ?: 10,
                feedbackScene = row.text("scene"),
                feedbackAnimation = row.text("animation"),
                keepTrying = true,
                rawFilmJson = row.toString(),
            )
        }

        if (m != null && m.edition == "a2") {
            val map = loadCatalogScript("a2", "grammatik/a2/catalog.js", "A2_FILMS") ?: return null
            val row = map.obj(n.toString()) ?: return null
            val chNo = row.long("chapter")?.toInt() ?: n
            return FilmDescriptor(
                chapter = n,
                kind = FilmKind.A2,
                edition = "a2",
                base = row.text("scene") ?: "k$n",
                sceneTag = row.text("tag"),
                set = if (chNo == 31) "laundry" else "a2studio",
                cast = row.strList("cast"),
                title = row.text("title") ?: m.title,
                langs = listOf("en"),
                minW = row.dbl("minW") ?: 5.2,
                sprites = listOf("mia", "finn"),
                chapterNo = chNo,
                rounds = row.long("rounds")?.toInt() ?: 10,
                feedbackScene = row.text("scene"),
                feedbackAnimation = row.text("animation"),
                keepTrying = true,
                rawFilmJson = row.toString(),
            )
        }

        if (entry == null || !entry.hero) return null
        val primary = primaryScene(entry)
        if (primary != null && primary.id in EXCLUDED_SCENES) return null

        val url = primary?.url.orEmpty()
        if (url.startsWith("grammatik/filme/")) {
            val map = loadCatalogScript("filme", "grammatik/filme/filme.js", "FILME") ?: return null
            val row = map.arr(n.toString()) ?: return null
            val set = (row.getOrNull(0) as? JsonPrimitive)?.content.orEmpty()
            val cast = (row.getOrNull(1) as? JsonPrimitive)?.content.orEmpty().split(' ').filter { it.isNotBlank() }
            val title = (row.getOrNull(2) as? JsonPrimitive)?.content ?: entry.title.ifEmpty { m?.title.orEmpty() }
            val story = (row.getOrNull(3) as? JsonPrimitive)?.content ?: entry.text
            return FilmDescriptor(
                chapter = n,
                kind = FilmKind.SharedB2,
                base = "k$n",
                set = set,
                cast = cast,
                title = title,
                story = story,
                langs = entry.langs ?: listOf("en"),
                cases = false,
                details = true,
                z0 = 4.0,
                opening = entry.opening,
            )
        }

        val slug = slugFromUrl(url)
        val opts = if (slug != null) loadOwnPageOptions(slug) else null
        val fb = opts?.get("feedback")
        val fbScene = when (fb) {
            is JsonPrimitive -> fb.content.takeIf { it.isNotBlank() && it != "false" }
            is JsonObject -> fb.text("scene")
            else -> null
        }
        val fbAnim = (fb as? JsonObject)?.text("animation")
        return FilmDescriptor(
            chapter = n,
            kind = FilmKind.OwnPage,
            base = opts?.text("base") ?: "k$n",
            sceneTag = opts?.text("sceneTag"),
            set = opts?.text("set").orEmpty(),
            sets = opts?.strList("sets").orEmpty(),
            cast = opts?.strList("cast").orEmpty(),
            title = entry.title.ifEmpty { primary?.title ?: m?.title.orEmpty() },
            story = entry.text,
            langs = opts?.strList("langs")?.takeIf { it.isNotEmpty() } ?: entry.langs ?: listOf("de", "en", "sw", "fr"),
            cases = opts?.bool("cases") == true,
            minW = opts?.dbl("minW") ?: 4.3,
            roomy = opts?.bool("roomy") == true,
            art = opts?.bool("art") == true,
            details = opts?.bool("details") == true,
            z0 = opts?.dbl("z0"),
            edge = opts?.dbl("edge"),
            corner = opts?.bool("corner") == true,
            clothes = opts?.strList("clothes").orEmpty(),
            feedbackScene = fbScene,
            feedbackAnimation = fbAnim,
            keepTrying = opts?.bool("keepTrying") == true,
            opening = entry.opening,
        )
    }

    /** Archived films kept beneath A1/A2 hero films (chapters 5 & 17 in 4 languages, and A1 earlier Watch). Excludes *Im Dorf*. */
    fun archivedFor(n: Int, chapter: Chapter, meta: ChapterMeta? = g.grammar.catalog?.chapters?.get(n), entry: FilmEntry? = g.grammar.catalog?.films?.get(n.toString())): List<ArchivedFilmOption> {
        if (meta == null || meta.edition.isEmpty()) return emptyList()
        val primary = entry?.let(::primaryScene)
        if (entry?.hero == true && primary != null && primary.id !in EXCLUDED_SCENES) {
            val slug = slugFromUrl(primary.url)
            val langs = entry.langs ?: listOf("de", "en", "fr", "sw")
            val names = mapOf("de" to "Deutsch", "en" to "English", "fr" to "Français", "sw" to "Kiswahili")
            return langs.map { l -> ArchivedFilmOption(id = "${primary.id}-$l", label = names[l] ?: l, lang = l, slug = slug) }
        }
        return if (chapter.hasEarlierWatch) listOf(ArchivedFilmOption(id = "watch", label = "Watch earlier film", isWatch = true)) else emptyList()
    }

    /** Resolves an archived own-page film descriptor (chapters 5 & 17) with `edition = ""` so `/film-audio?chapter=n` is queried. */
    suspend fun archivedFilmFor(chapter: Int, opt: ArchivedFilmOption): FilmDescriptor? {
        val slug = opt.slug ?: return null
        val opts = loadOwnPageOptions(slug) ?: return null
        val entry = g.grammar.catalog?.films?.get(chapter.toString())
        val lang = opt.lang ?: "de"
        return FilmDescriptor(
            chapter = chapter,
            kind = FilmKind.OwnPage,
            edition = "",
            base = opts.text("base") ?: "k$chapter",
            sceneTag = opts.text("sceneTag"),
            set = opts.text("set").orEmpty(),
            sets = opts.strList("sets").orEmpty(),
            cast = opts.strList("cast").orEmpty(),
            title = entry?.title.orEmpty(),
            story = entry?.text.orEmpty(),
            langs = listOf(lang),
            cases = opts.bool("cases") == true,
            minW = opts.dbl("minW") ?: 4.3,
            roomy = opts.bool("roomy") == true,
            art = opts.bool("art") == true,
            details = opts.bool("details") == true,
            z0 = opts.dbl("z0"),
            edge = opts.dbl("edge"),
            corner = opts.bool("corner") == true,
            clothes = opts.strList("clothes").orEmpty(),
            keepTrying = opts.bool("keepTrying") == true,
        )
    }

    /** Fetches and atomically caches a website JS module for runtime QuickJS canvas recording. */
    suspend fun fetchSiteScript(path: String): String? {
        val safeName = path.replace('/', '_').replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val diskPath = "site/films/script-$safeName"
        val live = attempt {
            val text = g.http.getText(g.versions.url(path))
            withContext(Dispatchers.IO) { g.files.writeText(diskPath, text) }
            text
        }.getOrNull()
        return live ?: withContext(Dispatchers.IO) { g.files.readText(diskPath) }
    }

    /** Fetches private `/film-audio?chapter=<n>[&edition=...]` cues (6-hour in-memory cache; invalidated on 401/403). */
    suspend fun fetchFilmAudio(chapter: Int, edition: String = "", force: Boolean = false): Map<String, AudioCue>? {
        val key = if (edition.isNotEmpty()) "$chapter:$edition" else "$chapter"
        val now = System.currentTimeMillis()
        audioLock.withLock {
            if (force) audioCache.remove(key)
            else audioCache[key]?.takeIf { now - it.first < AUDIO_TTL_MS }?.let { return it.second }
        }
        if (!g.account.signedIn && !g.site.openAccess) return null
        val url = "${AppConfig.WORKER}/film-audio?chapter=$chapter" + if (edition.isNotEmpty()) "&edition=$edition" else ""
        val body = try {
            if (g.account.signedIn) g.account.authed { tok ->
                try { g.http.get(url, mapOf("Authorization" to "Bearer $tok"), fresh = true).text }
                catch (e: HttpError) { throw ServerRefused(e.status, null, "film-audio") }
            } else g.http.get(url, fresh = true).text
        } catch (_: Exception) {
            return null
        }
        val cues = attempt {
            val root = AppJson.parseToJsonElement(body) as? JsonObject ?: return@attempt null
            val list = root.arr("cues") ?: return@attempt null
            LinkedHashMap<String, AudioCue>(list.size).apply {
                for (el in list) {
                    val o = el as? JsonObject ?: continue
                    val id = o.text("id") ?: continue
                    put(id, AudioCue(id = id, url = o.text("url"), seconds = o.dbl("seconds"), say = o.text("say")))
                }
            }
        }.getOrNull() ?: return null
        audioLock.withLock { audioCache[key] = System.currentTimeMillis() to cues }
        return cues
    }

    fun invalidateAudio(chapter: Int, edition: String = "") {
        val key = if (edition.isNotEmpty()) "$chapter:$edition" else "$chapter"
        audioCache.remove(key)
    }

    private suspend fun loadCatalogScript(key: String, path: String, globalName: String): JsonObject? = metaLock.withLock {
        when (key) {
            "a1" -> a1Catalog?.let { return it }
            "a2" -> a2Catalog?.let { return it }
            "filme" -> sharedB2Catalog?.let { return it }
        }
        val diskPath = "site/films/$key.js"
        val live = attempt {
            val text = g.http.getText(g.versions.url(path))
            withContext(Dispatchers.IO) { g.files.writeText(diskPath, text) }
            text
        }.getOrNull()
        val src = live ?: withContext(Dispatchers.IO) { g.files.readText(diskPath) } ?: return null
        val parsed = evalJsObject("${JsModuleStripper.strip(src)}\nJSON.stringify($globalName);") ?: return null
        when (key) {
            "a1" -> a1Catalog = parsed
            "a2" -> a2Catalog = parsed
            "filme" -> sharedB2Catalog = parsed
        }
        parsed
    }

    private suspend fun loadOwnPageOptions(slug: String): JsonObject? = metaLock.withLock {
        pageCache[slug]?.let { return it }
        val diskPath = "site/films/page-$slug.js"
        val live = attempt {
            val text = g.http.getText(g.versions.url("grammatik/$slug/main.js"))
            withContext(Dispatchers.IO) { g.files.writeText(diskPath, text) }
            text
        }.getOrNull()
        val src = live ?: withContext(Dispatchers.IO) { g.files.readText(diskPath) } ?: return null
        val parsed = parsePageMainJs(src) ?: return null
        pageCache[slug] = parsed
        parsed
    }

    private fun primaryScene(entry: FilmEntry) = entry.scenes.firstOrNull { it.id == entry.main } ?: entry.scenes.firstOrNull()

    private fun slugFromUrl(url: String): String? = PAGE_SLUG.find(url)?.groupValues?.get(1)

    companion object {
        private const val AUDIO_TTL_MS = 6L * 3_600_000L
        private val EXCLUDED_SCENES = setOf("dorf", "3d", "zauberstab")
        private val PAGE_SLUG = Regex("""^grammatik/([a-z0-9_-]+)/""", RegexOption.IGNORE_CASE)

        /** Evaluates a film page's `main.js` against a `playScene` stub to extract its options JSON dynamically. */
        suspend fun parsePageMainJs(source: String): JsonObject? {
            val stripped = JsModuleStripper.strip(source)
            val harness = """
                let __opts = null;
                function playScene(o) { __opts = o; }
                const document = { title: '', getElementById: () => ({ setAttribute(){}, textContent: '' }), querySelector: () => ({ textContent: '' }) };
                const location = { search: '' };
                function URLSearchParams() { return { get: () => null, has: () => false }; }
                $stripped
                __opts ? JSON.stringify(__opts) : "null";
            """.trimIndent()
            return evalJsObject(harness)
        }

        private suspend fun evalJsObject(code: String): JsonObject? = withContext(Dispatchers.Default) {
            val q = QuickJs.create(Dispatchers.Default)
            try {
                val raw = q.evaluate<Any?>(code, "film-meta.js", false) as? String ?: return@withContext null
                if (raw == "null") return@withContext null
                AppJson.parseToJsonElement(raw) as? JsonObject
            } catch (_: Exception) {
                null
            } finally {
                q.close()
            }
        }

        private fun JsonObject.strList(key: String): List<String> =
            (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList()

        private fun JsonObject.dbl(key: String): Double? =
            (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.intOrNull?.toDouble() }
    }
}
