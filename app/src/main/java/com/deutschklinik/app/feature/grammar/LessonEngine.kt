package com.deutschklinik.app.feature.grammar

import com.deutschklinik.app.net.AppJson
import com.deutschklinik.core.grammar.Catalog
import com.deutschklinik.core.grammar.Chapter
import com.deutschklinik.core.grammar.HelpInfo
import com.deutschklinik.core.grammar.Regenerated
import com.dokar.quickjs.QuickJs
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.Executors

/** The website's scripts the lessons need; all fetched from the live site and kept for offline starts. */
class SiteScripts(
    val grammar: String,
    val catalog: String,
    val illustrations: String,
    val vocabularyArt: String?,
    val lessonHelp: String?,
    val vocabulary: String?,
)

class LessonScriptError(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Runs the website's own lesson code in QuickJS and hands back plain data. The scripts see no network, no files and
 * no timers: only the stand-ins in `lesson-env.js`. Everything runs on one thread with a roomy stack.
 */
class LessonEngine(private val asset: (String) -> String) {
    private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(null, r, "lessons", 8L * 1024 * 1024) }.asCoroutineDispatcher()
    private val lock = Mutex()
    private var js: QuickJs? = null

    /** Starts afresh with these scripts and returns the chapter list. */
    suspend fun start(s: SiteScripts): Catalog = lock.withLock {
        withContext(dispatcher) {
            val hooked = hook(s.grammar)
            val q = QuickJs.create(dispatcher)
            try {
                q.memoryLimit = 128L * 1024 * 1024
                q.maxStackSize = 4L * 1024 * 1024
                q.run(asset("js/lesson-env.js"), "env")
                q.run(s.catalog + "\nwindow.__DK_LESSON_EXERCISES = typeof LESSON_EXERCISES !== 'undefined' ? LESSON_EXERCISES : {};", "catalog")
                q.run(s.illustrations, "illustrations")
                s.vocabularyArt?.let { runCatching { q.run(it, "vocabulary-art") } }
                s.vocabulary?.let { runCatching { q.run(it, "vocabulary") } }
                s.lessonHelp?.let { if (runCatching { q.run(it, "lesson-help") }.isFailure) q.run("delete window.LessonHelp;", "env") }
                q.run(hooked, "grammatik")
                q.run(asset("js/lesson-bridge.js"), "bridge")
                val catalog = AppJson.decodeFromString<Catalog>(q.text("window.__DK_EXPORT_CATALOG()"))
                if (catalog.groups.isEmpty()) throw LessonScriptError("empty catalogue")
                js?.close()
                js = q
                catalog
            } catch (e: Throwable) {
                q.close()
                throw if (e is Exception && e !is LessonScriptError) LessonScriptError(e.message ?: "script error", e) else e
            }
        }
    }

    /** Adds one lesson's script (`GRAM.add(…)`) and applies optional server corrections (`fixLesson`). */
    suspend fun register(n: Int, script: String, fixJson: String? = null) = use { q ->
        q.run(script, "lesson-$n")
        if (q.evaluate<Any?>("window.__DK_HAS_CHAPTER($n)", "app", false) != true) throw LessonScriptError("lesson $n did not register")
        if (!fixJson.isNullOrBlank()) q.run("window.__DK_APPLY_FIX($n, ${JsonPrimitive(fixJson).script()})", "fix-$n")
    }

    suspend fun chapter(n: Int, help: Map<String, String>? = null, keepItems: Boolean = false): Chapter = use { q ->
        val map = help?.let { m -> JsonObject(m.mapValues { JsonPrimitive(it.value) }).script() } ?: "null"
        val raw = q.text("window.__DK_SERIALIZE_CHAPTER($n, $map, $keepItems)")
        if (raw == "null") throw LessonScriptError("lesson $n is not loaded")
        AppJson.decodeFromString<Chapter>(raw)
    }

    /** A vocabulary topic as the bridge writes it; the vocabulary screens decode it. */
    suspend fun vocabulary(n: Int): String = use { it.text("window.__DK_SERIALIZE_VOCAB_CHAPTER($n)") }

    /** The drawing of a C1 word; [hide]: without the parts that give its meaning away. */
    suspend fun worldArt(n: Int, id: String, hide: Boolean): String? = use { it.text("window.__DK_WORLD_ART($n, ${JsonPrimitive(id).script()}, $hide)").takeIf(String::isNotEmpty) }
    /** The drawing for a word saved on a flashcard. */
    suspend fun payloadArt(card: String): String? = use { it.text("window.__DK_PAYLOAD_ART(${JsonPrimitive(card).script()})").takeIf(String::isNotEmpty) }
    /** The questions of a C1 round, made by the website's own `questions()`. */
    suspend fun worldQuestions(n: Int, ids: List<String>, count: Int, mode: String): String =
        use { it.text("window.__DK_WORLD_QUESTIONS($n, ${JsonArray(ids.map(::JsonPrimitive)).script()}, $count, ${JsonPrimitive(mode).script()})") }

    suspend fun regenerate(n: Int, exercise: String): Regenerated? = use { q ->
        q.text("window.__DK_REGEN_EXERCISE($n, ${JsonPrimitive(exercise).script()})").takeIf { it != "null" }?.let { AppJson.decodeFromString<Regenerated>(it) }
    }

    suspend fun helpInfo(): HelpInfo? = use { q ->
        q.text("window.__DK_HELP_INFO()").takeIf { it != "null" }?.let { AppJson.decodeFromString<HelpInfo>(it) }
    }

    /** Notes on free writing that need no network: pairs of kind and text. */
    suspend fun freeNotes(n: Int, exercise: String, text: String, lang: String): List<Pair<String, String>> = use { q ->
        val args = listOf(exercise, text, lang).joinToString(", ") { JsonPrimitive(it).script() }
        val a = AppJson.parseToJsonElement(q.text("window.__DK_FREE_NOTES($n, $args)"))
        if (a is JsonNull) emptyList() else (a as JsonArray).map { (it as JsonArray)[0].jsonPrimitive.content to it[1].jsonPrimitive.content }
    }

    /** After a change of account no lesson of the previous person stays loaded. */
    suspend fun forgetLessons(only: Int? = null) {
        if (js == null) return
        use { it.run("if (window.GRAM && GRAM._test && GRAM._test.CH) for (const k of Object.keys(GRAM._test.CH)) if (${only == null} || Number(k) === ${only ?: 0}) delete GRAM._test.CH[k];", "app") }
    }

    private suspend fun <T> use(block: suspend (QuickJs) -> T): T = lock.withLock {
        withContext(dispatcher) {
            val q = js ?: throw LessonScriptError("engine not started")
            try { block(q) } catch (e: com.dokar.quickjs.QuickJsException) { throw LessonScriptError(e.message ?: "script error", e) }
        }
    }

    private suspend fun QuickJs.run(code: String, name: String) { evaluate<Any?>("$code\n;undefined;", "$name.js", false) }
    private suspend fun QuickJs.text(code: String): String = evaluate<Any?>(code, "app.js", false) as? String ?: throw LessonScriptError("no answer from $code".take(80))

    companion object {
        private const val EXPORT = ";window.__DK_EXPORT={GROUPS,READY,A1B1_NO,SOURCE_NO,K,ART,gNo,topicNo," +
            "WERKSTATT:typeof WERKSTATT!=='undefined'?WERKSTATT:{},SPEAK:typeof SPEAK!=='undefined'?SPEAK:{}," +
            "hasWatch:typeof hasWatch!=='undefined'?hasWatch:null," +
            "hasEarlierWatch:typeof hasEarlierWatch!=='undefined'?hasEarlierWatch:null," +
            "fixLesson:typeof fixLesson!=='undefined'?fixLesson:null," +
            "englishFilm:typeof englishFilm!=='undefined'?englishFilm:null};})();"

        /** grammatik.js is one closed function; its last line is where its tables can be handed out. */
        fun hook(grammar: String): String {
            val at = grammar.lastIndexOf("})();")
            if (at < 0) throw LessonScriptError("grammatik.js has a new shape")
            return grammar.substring(0, at) + EXPORT + grammar.substring(at + 5)
        }

        /** JSON that is also safe inside a script (U+2028/9 end a line in old JavaScript). */
        private fun kotlinx.serialization.json.JsonElement.script(): String = toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
    }
}
