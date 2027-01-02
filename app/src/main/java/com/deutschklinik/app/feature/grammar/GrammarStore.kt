package com.deutschklinik.app.feature.grammar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.deutschklinik.app.data.AtomicStore
import com.deutschklinik.app.feature.account.AccountStore
import com.deutschklinik.app.feature.account.accountDir
import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.net.Http
import com.deutschklinik.app.net.HttpError
import com.deutschklinik.app.net.SiteVersions
import com.deutschklinik.app.net.Supabase
import com.deutschklinik.app.net.arr
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.net.bool
import com.deutschklinik.app.net.json
import com.deutschklinik.app.net.long
import com.deutschklinik.app.net.obj
import com.deutschklinik.app.net.rows
import com.deutschklinik.app.net.text
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.app.state.Level
import com.deutschklinik.app.state.SiteSettingsStore
import com.deutschklinik.core.Iso
import com.deutschklinik.core.account.ServerRefused
import com.deutschklinik.core.grammar.LivTopic
import com.deutschklinik.core.grammar.LivVisualPractice
import com.deutschklinik.core.grammar.LivReview
import com.deutschklinik.core.grammar.Attempt
import com.deutschklinik.core.grammar.Catalog
import com.deutschklinik.core.grammar.Chapter
import com.deutschklinik.core.grammar.ChapterMeta
import com.deutschklinik.core.grammar.Exercise
import com.deutschklinik.core.grammar.ExerciseSession
import com.deutschklinik.core.grammar.HelpInfo
import com.deutschklinik.core.grammar.Place
import com.deutschklinik.core.grammar.PlaceServer
import com.deutschklinik.core.grammar.Places
import com.deutschklinik.core.grammar.Results
import com.deutschklinik.core.grammar.ResultsServer
import com.deutschklinik.core.grammar.ServerProblem
import com.deutschklinik.core.grammar.UserFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.util.UUID

/** Why a chapter doesn't open. */
class LessonProblem(val kind: Kind) : Exception(kind.name) { enum class Kind { Locked, Refused, Unavailable, NotReady } }

/** A chapter on screen with the answers given so far; both survive turning the phone. */
class OpenChapter(val n: Int, first: Chapter) {
    var chapter by mutableStateOf(first)
    val sessions = mutableStateMapOf<String, ExerciseSession>()
    // The owner's chapter survives rotation and scrolling. It is cleared when the account changes.
    var visualPractice by mutableStateOf<LivVisualPractice?>(null)
    var visualAnchor by mutableStateOf<String?>(null)
    var reviewAt by mutableStateOf<Long?>(null)

    fun observeVisual(s: ExerciseSession) {
        val old = visualPractice ?: return
        val next = old.observe(s)
        if (old.focus == null && next.focus != null) visualAnchor = s.exercise.id
        visualPractice = next
    }
    val closed = mutableStateMapOf<String, Boolean>()
    /** Which speaking cards are turned over: 's' the solution, 'a' the other form. */
    val spoken = mutableStateMapOf<Int, Char>()
    /** Search fields of the reference lists. */
    val queries = mutableStateMapOf<Int, String>()
    val columns = HashMap<Int, List<ListColumn>>()
    var round by mutableIntStateOf(0)
    fun session(x: Exercise): ExerciseSession = sessions.getOrPut(x.id) { ExerciseSession.start(x) }
}

/** Chapters, lessons, results and "Weitermachen": the grammar half of `grammatik.js`, for grammar and vocabulary. */
class GrammarStore(
    private val http: Http, private val versions: SiteVersions, private val files: AtomicStore,
    private val account: AccountStore, private val site: SiteSettingsStore, private val scope: CoroutineScope, asset: (String) -> String,
) {
    var catalog by mutableStateOf<Catalog?>(null); private set
    var failed by mutableStateOf(false); private set
    var help by mutableStateOf<HelpInfo?>(null); private set
    /** Grows with every change of results or place, so the pages draw them again. */
    var tick by mutableIntStateOf(0); private set

    private val visualTopics by lazy { runCatching { LivTopic.read(asset("liv-topics.json")) }.getOrDefault(emptyMap()) }
    private val engine = LessonEngine(asset)
    private val startLock = Mutex(); private val lessonLock = Mutex()
    private var started = false; private var checked = false
    private val registered = HashMap<Int, Int>()
    private val open = object : LinkedHashMap<Int, OpenChapter>(4, .75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, OpenChapter>) = size > 4 }
    private var generation = 0

    private fun dir(user: String?) = user?.let(::accountDir) ?: "guest"
    private fun disk(name: String) = object : UserFiles {
        override fun read(user: String?) = files.readText("${dir(user)}/$name")
        override fun write(user: String?, text: String) = try { files.writeText("${dir(user)}/$name", text); true } catch (_: IOException) { false }
        override fun delete(user: String?) = files.delete("${dir(user)}/$name")
    }

    private suspend fun <T> server(block: suspend (String) -> T): T = try { account.authed(block) } catch (e: ServerRefused) { throw ServerProblem(e.message, e) } catch (e: IOException) { throw ServerProblem(e.message, e) }

    val results = Results(object : ResultsServer {
        override suspend fun send(user: String, rows: List<Attempt>) { server { t ->
            account.api.call("/rest/v1/grammar_results?on_conflict=user_id,attempt_id", "POST", JsonArray(rows.map { row(it, user) }), t, mapOf("Prefer" to "resolution=ignore-duplicates,return=minimal"))
        } }
        override suspend fun page(user: String, after: Long): List<Pair<Long, Attempt>> = server { t ->
            account.api.call("/rest/v1/grammar_results?select=id,attempt_id,chapter,exercise,score,total,passed,created_at&order=id.asc&limit=1000&id=gt.$after&user_id=eq.$user", token = t).rows().mapNotNull { r ->
                (r.long("id") ?: return@mapNotNull null) to Attempt(r.text("attempt_id").orEmpty(), user, r.long("chapter")?.toInt() ?: return@mapNotNull null, r.text("exercise").orEmpty(),
                    r.long("score")?.toInt() ?: 0, r.long("total")?.toInt() ?: 0, r.bool("passed") == true, Iso.ms(r.text("created_at")) ?: 0, sent = true)
            }
        }
    }, disk("results.json"), System::currentTimeMillis) { UUID.randomUUID().toString() }

    val places = Places(object : PlaceServer {
        override suspend fun get(user: String): Place? = server { t -> account.api.call("/rest/v1/learner_places?select=place,at&user_id=eq.$user", token = t) }.rows().firstOrNull()?.let { r ->
            val p = r.obj("place") ?: return@let null; Place(p.long("ch")?.toInt() ?: return@let null, p.text("part"), Iso.ms(r.text("at")) ?: return@let null)
        }
        override suspend fun put(user: String, place: Place) { server { t ->
            account.api.call("/rest/v1/learner_places?on_conflict=user_id", "POST", json("user_id" to user, "place" to json("ch" to place.ch, "part" to place.part), "at" to Iso.text(place.at)), t, mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"))
        } }
    }, disk("place.json"), System::currentTimeMillis)

    private fun row(a: Attempt, user: String) = json("user_id" to user, "attempt_id" to a.aid, "chapter" to a.ch, "exercise" to a.ex, "score" to a.score, "total" to a.total,
        "passed" to a.passed, "answers" to a.ans, "created_at" to Iso.text(a.at))

    init {
        results.open(account.user?.id); places.open(account.user?.id)
        account.onChange.add { u -> changed(u?.id) }
        account.unsent.add(object : AccountStore.Unsent {
            override suspend fun settle(): Boolean { places.push(); return results.settle() }
            override val stored get() = !results.unsaved
        })
    }

    private fun changed(user: String?) {
        if (results.user != user) {
            results.user?.let { files.deleteTree("${dir(it)}/liv-review-v2") }
            generation++; results.open(user); places.open(user); open.clear(); registered.clear(); placeJob?.cancel(); syncJob?.cancel(); syncJob = null
            scope.launch { attempt { engine.forgetLessons() } }
        }
        tick++; if (user != null) refresh()
    }

    // --- results and place ---
    val pass: Double get() = account.passMark / 100.0
    fun passed(a: Attempt?): Boolean = a != null && a.total > 0 && a.ratio >= pass
    fun progress(n: Int): Pair<Int, Int> { val g = catalog?.exercises(n).orEmpty().filter { it.isGraded }; return g.count { passed(results.best(n, it.id)) } to g.size }

    private var syncJob: Job? = null; private var placeJob: Job? = null
    /** Reads what is new and sends what waits. Tries again by itself while something waits. */
    fun refresh() { if (account.signedIn && syncJob?.isActive != true) syncJob = scope.launch { places.pull(); tick++; results.pull(); tick++; drain() } }
    private fun sync() { if (account.signedIn && syncJob?.isActive != true) syncJob = scope.launch { drain() } }
    private suspend fun drain() {
        while (results.waiting > 0 && account.signedIn) { results.send(); tick++; if (results.waiting > 0) delay(if (results.failed) 15_000 else 300) }
    }

    fun record(n: Int, s: ExerciseSession) {
        val r = s.result ?: return; record(n, s.exercise.id, r.score, r.total, r.passed, r.items.map { it.given })
    }
    fun record(n: Int, ex: String, score: Int, total: Int, passed: Boolean, given: List<String>) { results.record(n, ex, score, total, passed, given); note(n, "ue-$ex"); tick++; sync() }

    fun note(n: Int, part: String? = null) {
        val m = catalog?.chapters?.get(n) ?: return; if (!m.ready || m.ref) return
        if (places.note(n, part)) { placeJob?.cancel(); placeJob = scope.launch { delay(2000); while (!places.push()) delay(30_000) } }
        tick++
    }

    fun onForeground() { if (account.signedIn) { syncJob?.cancel(); syncJob = null; refresh() } }
    fun onBackground() { if (account.signedIn) scope.launch { places.push(); results.send() } }

    /** The two practice parts of "Download my data" (`exportData`, index.html). */
    suspend fun practice(): JsonObject {
        val u = account.user?.id ?: return JsonObject(emptyMap()); val all = ArrayList<JsonElement>(); var after = 0L
        while (true) { val p = account.authed { account.api.call("/rest/v1/grammar_results?select=*&order=id.asc&limit=1000&id=gt.$after&user_id=eq.$u", token = it) }.rows(); if (p.isEmpty()) break; all.addAll(p); after = p.maxOf { it.long("id") ?: Long.MAX_VALUE } }
        return JsonObject(mapOf("practice" to JsonArray(all), "pending_practice" to JsonArray(results.attempts.filter { !it.sent }.map { row(it, u) })))
    }

    // --- chapter list ---
    private val scripts = mapOf("grammar" to "grammatik/grammatik.js", "catalog" to "grammatik/catalog.js", "illustrations" to "grammatik/illustrations.js", "art" to "grammatik/vocabulary-art.js", "world" to "grammatik/vocabulary.js", "help" to "js/lesson-help.js")
    private fun stamp() = scripts.values.joinToString(",") { versions.version(it).orEmpty() }
    private fun stored(): SiteScripts? {
        fun f(k: String) = files.readText("site/$k.js")
        return SiteScripts(f("grammar") ?: return null, f("catalog") ?: return null, f("illustrations") ?: return null, f("art"), f("help"), f("world"))
    }

    /** Shows the chapter list: the stored one at once, then a newer one from the website. */
    suspend fun ensureCatalog(): Boolean {
        if (catalog == null) attempt { files.readText("site/catalog.json")?.let { catalog = AppJson.decodeFromString<Catalog>(it) }; files.readText("site/help.json")?.let { help = AppJson.decodeFromString<HelpInfo>(it) } }
        if (checked) return true
        return startEngine(update = true) || catalog != null
    }

    /** Whether chapter [n] is a vocabulary topic according to the cached or live catalogue; null when unknown. */
    fun isVocabChapter(n: Int): Boolean? {
        if (catalog == null) attempt { files.readText("site/catalog.json")?.let { catalog = AppJson.decodeFromString<Catalog>(it) } }
        return catalog?.chapters?.get(n)?.vocab
    }

    private suspend fun startEngine(update: Boolean): Boolean = startLock.withLock {
        if (started && (checked || !update)) return true
        if (!started) withContext(Dispatchers.IO) { stored() }?.let { s -> attempt { begin(s) } }
        if (started && !update) return true
        val online = attempt { versions.refresh() }.getOrDefault(false)
        if (online && (!started || files.readText("site/stamp") != stamp())) attempt {
            val want = stamp()
            val got = coroutineScope { scripts.map { (k, path) -> async { k to attempt { http.getText(versions.url(path)) } } }.map { it.await() } }.toMap()
            begin(SiteScripts(got.getValue("grammar").getOrThrow(), got.getValue("catalog").getOrThrow(), got.getValue("illustrations").getOrThrow(), got.getValue("art").getOrNull(), got.getValue("help").getOrNull(), got.getValue("world").getOrNull()))
            withContext(Dispatchers.IO) {
                for ((k, t) in got) t.getOrNull()?.let { files.writeText("site/$k.js", it) }
                files.writeText("site/stamp", want)
            }
        }.onFailure { android.util.Log.w("Grammar", "scripts: $it") }
        if (online) checked = started
        failed = !started && catalog == null
        started
    }

    private suspend fun begin(s: SiteScripts) {
        val c = engine.start(s); registered.clear(); started = true
        val h = engine.helpInfo(); catalog = c; help = h; failed = false
        attempt { withContext(Dispatchers.IO) { files.writeText("site/catalog.json", AppJson.encodeToString(Catalog.serializer(), c)); if (h != null) files.writeText("site/help.json", AppJson.encodeToString(HelpInfo.serializer(), h)) } }
    }

    /** `allowed(n)`: open without an account, or a level this account has. */
    fun allowed(m: ChapterMeta): Boolean {
        if (site.openAccess) return true
        val p = account.profile ?: return false
        return Level.of(m.level)?.let(account::canOpen) ?: (account.isStaff || p.unlocked.isNotEmpty())
    }

    // --- what the learner folded open in the list (`gd_toc`) ---
    private val folds = androidx.compose.runtime.mutableStateMapOf<String, Boolean>().also { m -> attempt { (AppJson.parseToJsonElement(files.readText("toc.json") ?: "{}") as JsonObject).forEach { (k, v) -> (v as? JsonPrimitive)?.content?.toBooleanStrictOrNull()?.let { m[k] = it } } } }
    fun folded(key: String): Boolean? = folds[key]
    fun fold(changes: Map<String, Boolean>) { folds.putAll(changes); val text = JsonObject(folds.mapValues { JsonPrimitive(it.value) }).toString(); scope.launch(Dispatchers.IO) { attempt { files.writeText("toc.json", text) } } }

    // --- lessons ---
    private fun headers(token: String?) = buildMap { put("apikey", AppConfig.SUPABASE_PUBLIC_KEY); token?.let { put("Authorization", "Bearer $it") } }

    /** The server decides at every opening; without a connection the copy on this device opens. */
    private suspend fun fetch(query: String, copy: String): String {
        val url = "${AppConfig.SUPABASE}/functions/v1/lessons?$query"; val u = account.user?.id; val path = "${dir(u)}/lessons/$copy"
        suspend fun load(): String {
            val t = if (account.signedIn) account.authed { tok -> try { http.get(url, headers(tok), fresh = true).text } catch (e: HttpError) { throw ServerRefused(e.status, null, "lesson") } } else http.get(url, headers(null), fresh = true).text
            if (account.user?.id == u) attempt { withContext(Dispatchers.IO) { files.writeText(path, t) } }
            return t
        }
        val have = withContext(Dispatchers.IO) { files.readText(path) }
        val status = try {
            // On a slow line a chapter that is already here doesn't keep the learner waiting.
            if (have == null) return load()
            withTimeoutOrNull(5000) { load() }?.let { return it }; 0
        } catch (e: ServerRefused) { e.status } catch (e: HttpError) { e.status } catch (e: IOException) { 0 }
        if (status == 401 || status == 403) { files.delete(path); throw LessonProblem(LessonProblem.Kind.Refused) }
        return have ?: throw LessonProblem(LessonProblem.Kind.Unavailable)
    }

    private fun needsFix(n: Int): Boolean = catalog?.films?.get(n.toString())?.fix == true
    private fun lessonStamp(script: String, fix: String?): Int = 31 * script.hashCode() + (fix?.hashCode() ?: 0)

    /** Corrections of a lesson's texts and accepted answers (`k<n>-lesson|fix|-`, `grammatik.js:1389-1392`). */
    private suspend fun fetchFix(n: Int): String? {
        val u = account.user?.id; val path = "${dir(u)}/lessons/$n-fix.json"
        val have = withContext(Dispatchers.IO) { files.readText(path) }
        if (!account.signedIn && !site.openAccess) return have
        val url = "${AppConfig.WORKER}/film-audio?chapter=$n"
        val body = try {
            withTimeoutOrNull(4000) {
                if (account.signedIn) account.authed { tok ->
                    try { http.get(url, mapOf("Authorization" to "Bearer $tok"), fresh = true).text }
                    catch (e: HttpError) { throw ServerRefused(e.status, null, "fix") }
                } else http.get(url, fresh = true).text
            }
        } catch (e: ServerRefused) {
            if (e.status == 401 || e.status == 403) { files.delete(path); return null }
            return have
        } catch (e: HttpError) {
            if (e.status == 401 || e.status == 403) { files.delete(path); return null }
            return have
        } catch (_: IOException) {
            return have
        } ?: return have
        val say = attempt {
            val root = AppJson.parseToJsonElement(body) as? JsonObject ?: return@attempt null
            val cues = root.arr("cues") ?: return@attempt null
            val cue = cues.firstOrNull { (it as? JsonObject)?.text("id") == "k$n-lesson|fix|-" } as? JsonObject ?: return@attempt null
            val s = cue.text("say")?.takeIf { it.isNotBlank() } ?: return@attempt null
            if (AppJson.parseToJsonElement(s) !is JsonObject) return@attempt null
            s
        }.getOrNull()
        if (account.user?.id == u) attempt {
            withContext(Dispatchers.IO) {
                if (say != null) files.writeText(path, say) else files.delete(path)
            }
        }
        return say
    }

    private suspend fun load(n: Int, lang: String): Chapter {
        if (!startEngine(update = false)) throw LessonProblem(LessonProblem.Kind.Unavailable)
        val m = catalog?.chapters?.get(n) ?: throw LessonProblem(LessonProblem.Kind.NotReady)
        if (!m.ready) throw LessonProblem(LessonProblem.Kind.NotReady)
        if (!allowed(m)) throw LessonProblem(LessonProblem.Kind.Locked)
        val gen = generation
        val (script, map, fix) = coroutineScope {
            val s = async { fetch("chapter=$n", "$n.js") }
            val h = async { if (lang == "de" || m.vocab || !(m.ref || m.level in HELP_LEVELS)) null else attempt { translation(n, lang) }.getOrNull() }
            val f = async { if (needsFix(n)) fetchFix(n) else null }
            Triple(s.await(), h.await(), f.await())
        }
        if (gen != generation) throw LessonProblem(LessonProblem.Kind.Unavailable)
        val stamp = lessonStamp(script, fix)
        return lessonLock.withLock {
            if (registered[n] != stamp) { engine.register(n, script, fix); registered[n] = stamp }
            view(engine.chapter(n, map), lang, map)
        }
    }

    private suspend fun translation(n: Int, lang: String): Map<String, String>? =
        (AppJson.parseToJsonElement(fetch("chapter=$n&help=$lang", "$n-$lang.json")) as? JsonObject)?.obj("map")?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.takeIf { it !is JsonNull }?.let { k to it.content } }?.toMap()

    private fun view(c: Chapter, lang: String, map: Map<String, String>?) = if (!c.helpEligible) c else c.copy(uiLang = lang, helpMissing = lang != "de" && map == null)

    fun kept(n: Int): OpenChapter? = open[n]

    /** Opens a chapter, or checks again that the one on screen may be shown. */
    suspend fun chapter(n: Int): OpenChapter {
        open[n]?.let { o ->
            val refreshedScript = attempt { fetch("chapter=$n", "$n.js") }.onFailure {
                if ((it as? LessonProblem)?.kind == LessonProblem.Kind.Refused) {
                    open.remove(n); registered.remove(n); attempt { engine.forgetLessons(n) }; throw it
                }
            }.getOrNull()
            if (needsFix(n) && o.sessions.values.all { it.result == null }) {
                val fix = fetchFix(n)
                val script = refreshedScript ?: withContext(Dispatchers.IO) { files.readText("${dir(account.user?.id)}/lessons/$n.js") }
                if (script != null) {
                    val stamp = lessonStamp(script, fix)
                    if (registered[n] != stamp) {
                        val lang = o.chapter.uiLang
                        val map = if (lang == "de") null else attempt { translation(n, lang) }.getOrNull()
                        o.chapter = lessonLock.withLock {
                            engine.register(n, script, fix); registered[n] = stamp
                            view(engine.chapter(n, map), lang, map)
                        }
                        o.sessions.clear()
                    }
                }
            }
            return o
        }
        val gen = generation; val c = load(n, account.helpLang)
        if (gen != generation) throw LessonProblem(LessonProblem.Kind.Unavailable)
        val o = OpenChapter(n, c)
        if (com.deutschklinik.app.BuildConfig.LIV_VISUAL_PRACTICE && c.level == "A1") {
            val user = account.user?.id
            val (topic, date) = withContext(Dispatchers.IO) {
                val t = visualTopics[n]
                val path = "${dir(user)}/liv-review-v2/$n"
                val at = if (user != null && t != null) files.readText(path)?.toLongOrNull() else null
                if (at != null && LivReview.status(at, System.currentTimeMillis()) == LivReview.None) {
                    files.delete(path)
                    t to null
                } else t to at
            }
            if (gen != generation) throw LessonProblem(LessonProblem.Kind.Unavailable)
            o.visualPractice = topic?.let { LivVisualPractice(it) }
            o.reviewAt = date
        }
        return o.also { open[n] = it }
    }

    fun saveVisualDate(o: OpenChapter, at: Long?): Boolean {
        val user = account.user?.id ?: return false
        if (open[o.n] !== o || o.visualPractice == null) return false
        val path = "${dir(user)}/liv-review-v2/${o.n}"
        return try {
            if (at == null) files.delete(path) else files.writeText(path, at.toString())
            o.reviewAt = at
            true
        } catch (_: IOException) { false }
    }

    /** The same chapter with its explanations in another language; answers stay. */
    suspend fun translate(o: OpenChapter, lang: String) {
        val map = if (lang == "de") null else attempt { translation(o.n, lang) }.getOrNull()
        ensureRegistered(o.n)
        o.chapter = lessonLock.withLock { view(engine.chapter(o.n, map, keepItems = true), lang, map) }
    }

    private suspend fun ensureRegistered(n: Int) {
        if (registered[n] == null) {
            startEngine(update = false)
            val u = account.user?.id
            val s = files.readText("${dir(u)}/lessons/$n.js") ?: return
            val fix = if (needsFix(n)) files.readText("${dir(u)}/lessons/$n-fix.json") else null
            val stamp = lessonStamp(s, fix)
            lessonLock.withLock { engine.register(n, s, fix); registered[n] = stamp }
        }
    }

    /** "Neu": empty again, with new sentences where the lesson makes them up. */
    suspend fun reset(o: OpenChapter, x: Exercise) {
        val fresh = if (x.hasGenerator) attempt { ensureRegistered(o.n); engine.regenerate(o.n, x.id)?.items }.getOrNull() else null
        o.sessions[x.id] = if (fresh.isNullOrEmpty()) ExerciseSession.start(x) else ExerciseSession.start(x, fresh)
    }

    suspend fun freeNotes(n: Int, x: String, text: String, lang: String) = attempt { ensureRegistered(n); engine.freeNotes(n, x, text, lang) }.getOrDefault(emptyList())
    suspend fun vocabulary(n: Int): String { load(n, "de"); return lessonLock.withLock { engine.vocabulary(n) } }

    // C1 topics
    suspend fun worldArt(n: Int, id: String, hide: Boolean): String? { ensureRegistered(n); return engine.worldArt(n, id, hide) }
    suspend fun payloadArt(card: String): String? = if (startEngine(update = false)) engine.payloadArt(card) else null
    suspend fun worldQuestions(n: Int, ids: List<String>, count: Int, mode: String): String { ensureRegistered(n); return engine.worldQuestions(n, ids, count, mode) }

    companion object { private val HELP_LEVELS = setOf("A1", "A2", "B1") }
}
