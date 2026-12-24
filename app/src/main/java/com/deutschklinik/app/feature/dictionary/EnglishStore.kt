package com.deutschklinik.app.feature.dictionary

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.deutschklinik.app.net.Http
import com.deutschklinik.app.net.HttpError
import com.deutschklinik.app.net.SiteVersions
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.core.JsonScanner
import com.deutschklinik.core.dictionary.DefinitionParser
import com.deutschklinik.core.dictionary.Headword
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.io.File
import java.io.IOException

/**
 * English for meanings and examples. The site ships it in 256 small files, named by the first two digits of the
 * definition's fingerprint; entries without one there ask the server.
 */
class EnglishStore(private val dir: File, private val http: Http, private val versions: SiteVersions, private val prefs: SharedPreferences, private val scope: CoroutineScope) {
    sealed interface Offline { data object No : Offline; data class Saving(val progress: Float) : Offline; data object Saved : Offline; data object Failed : Offline }

    var offline by mutableStateOf<Offline>(if (prefs.getString("dict_offline", null) != null) Offline.Saved else Offline.No); private set
    private var job: Job? = null

    init { dir.mkdirs() }

    private fun file(path: String) = File(dir, path.substringAfterLast('/').removeSuffix(".json") + "-" + version(path) + ".json")
    private fun version(path: String) = versions.version(if (path == CURATED) CURATED else SHARD) ?: "0"
    private fun address(path: String) = "${AppConfig.SITE}/$path?v=${version(path)}"

    /** The file from the device; else from the site; else the last version kept on the device. */
    private suspend fun load(path: String): ByteArray? = withContext(Dispatchers.IO) {
        val f = file(path)
        if (f.exists()) return@withContext f.readBytes()
        val stem = f.name.substringBefore('-') + "-"
        val older = dir.listFiles { x -> x.name.startsWith(stem) && x.name.endsWith(".json") }?.maxByOrNull { it.lastModified() }
        val bytes = attempt { http.get(address(path)).body }.getOrNull() ?: return@withContext older?.readBytes()
        attempt { JsonScanner(bytes).skip(); val tmp = File(dir, f.name + ".part"); tmp.writeBytes(bytes); if (tmp.renameTo(f)) older?.takeIf { it != f }?.delete() }
        bytes
    }

    private fun items(scan: JsonScanner): Map<String, String> {
        val out = HashMap<String, String>()
        scan.array {
            var key = ""; var en = ""
            scan.obj { k -> when (k) { "key" -> key = scan.stringOrEmpty(); "en" -> en = scan.stringOrEmpty(); else -> scan.skip() } }
            if (key.isNotEmpty() && en.isNotBlank()) out[key] = en
        }
        return out
    }

    private fun pick(json: ByteArray?, hash: String): Map<String, String>? {
        if (json == null) return null
        var found: Map<String, String>? = null
        val scan = JsonScanner(json)
        attempt { scan.obj { k -> if (k == hash && found == null) found = items(scan) else scan.skip() } }
        return found
    }

    /** `s0` and `e0:0` … to English. Throws when nothing is there and the server can't help now. */
    suspend fun translations(e: Headword, html: String): Map<String, String> {
        val (hash, count) = withContext(Dispatchers.Default) { DefinitionParser.fingerprint(e.word, html) to DefinitionParser.english(html).size }
        if (count == 0) return emptyMap()
        pick(load(CURATED), hash)?.let { return it }
        pick(load("content/english/${hash.take(2)}.json"), hash)?.let { return it }
        val out = HashMap<String, String>()
        for (batch in 0 until (count + BATCH - 1) / BATCH) {
            val url = "${AppConfig.WORKER}/english?source=$hash&batch=$batch"
            val body = try { http.get(url).body } catch (x: HttpError) {
                if (x.status != 404 || !e.ai) throw x
                // A published AI entry nobody has opened in English yet: the server translates its own copy once.
                val reply = http.request("POST", url, buildJsonObject { put("id", JsonPrimitive(e.id)); put("word", JsonPrimitive(e.word)); put("definition", JsonPrimitive(html)) })
                if (!reply.ok) throw HttpError(reply.status, "") else reply.body
            }
            val scan = JsonScanner(body)
            scan.obj { k -> if (k == "items") out.putAll(items(scan)) else scan.skip() }
        }
        return out
    }

    /** "Save for offline use": definitions and all 256 English files. */
    fun saveForOffline(dictionary: DictionaryStore) {
        if (job?.isActive == true) return
        offline = Offline.Saving(.01f)
        job = scope.launch {
            val ok = attempt {
                dictionary.ensureDefinitions { f -> scope.launch { if (offline is Offline.Saving) offline = Offline.Saving(.02f + .35f * (f ?: 0f)) } }
                load(CURATED)
                val all = (0 until 256).map { "content/english/%02x.json".format(it) }
                all.chunked(8).forEachIndexed { i, part ->
                    coroutineScope { part.map { async { load(it) } }.awaitAll() }
                    if (part.any { !file(it).exists() }) throw IOException("English files missing")
                    offline = Offline.Saving(.38f + .62f * (i + 1) * 8 / 256)
                }
            }.isSuccess
            if (ok) prefs.edit { putString("dict_offline", version(SHARD)) }
            offline = if (ok) Offline.Saved else Offline.Failed
        }
    }

    companion object {
        const val CURATED = "content/dictionary-english.json"
        const val SHARD = "content/english/{xx}.json"
        private const val BATCH = 10
    }
}
