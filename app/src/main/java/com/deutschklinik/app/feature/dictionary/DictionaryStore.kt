package com.deutschklinik.app.feature.dictionary

import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.deutschklinik.app.net.Http
import com.deutschklinik.app.net.SiteVersions
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.core.dictionary.AiEntry
import com.deutschklinik.core.dictionary.DefRow
import com.deutschklinik.core.dictionary.DictIndex
import com.deutschklinik.core.dictionary.Headword
import com.deutschklinik.core.indexJsonArray
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.PushbackInputStream
import java.io.RandomAccessFile
import java.util.zip.GZIPInputStream

/**
 * The dictionary on the device. The word index stays in memory; the definitions (17 MB) lie unpacked in a file
 * and are read one at a time. Index and definitions always belong to the same version: row numbers link them.
 */
class DictionaryStore(private val dir: File, private val http: Http, private val versions: SiteVersions, private val prefs: SharedPreferences, private val scope: CoroutineScope) {
    sealed interface State {
        data object Idle : State
        data class Loading(val progress: Float?) : State
        data object Ready : State
        data object Failed : State
    }

    var state by mutableStateOf<State>(State.Idle); private set
    var index by mutableStateOf<DictIndex?>(null); private set
    var recent by mutableStateOf(prefs.getString("dict_recent", null)?.split('\n').orEmpty().filter { it.isNotEmpty() }); private set
    var hasDefinitions by mutableStateOf(false); private set

    /** The version pair in use, and the definitions of that pair once they are open. */
    private var pair: Pair<String, String>? = prefs.getString("dict_pair", null)?.split('|')?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
    private var rows: Rows? = null
    private val coreLock = Mutex()
    private val defsLock = Mutex()
    private var aiEntries: List<AiEntry> = emptyList()

    init { dir.mkdirs() }

    private class Rows(val file: RandomAccessFile, val at: IntArray) {
        @Synchronized fun read(i: Int): ByteArray { val b = ByteArray(at[i + 1] - at[i]); file.seek(at[i].toLong()); file.readFully(b); return b }
    }

    private fun coreFile(v: String) = File(dir, "core-$v.json")
    private fun defsFile(v: String) = File(dir, "defs-$v.json")
    private fun rowsFile(v: String) = File(dir, "defs-$v.rows")
    private fun current() = (versions.version("core.bin") ?: "0") to (versions.version("defs.bin") ?: "0")

    /** Loads the word index: from the device, or from the site the first time. */
    suspend fun ensureCore(): Boolean = coreLock.withLock {
        if (index != null) return true
        state = State.Loading(null)
        val saved = pair?.takeIf { coreFile(it.first).exists() }
        val ok = attempt {
            if (saved != null) attempt { install(saved) }.getOrElse { coreFile(saved.first).delete(); fetchCore() } else fetchCore()
        }.onFailure { Log.w(TAG, "index: $it") }.isSuccess
        state = if (ok) State.Ready else State.Failed
        if (ok) {
            scope.launch { loadAiEntries() }
            if (saved != null) scope.launch { fetchNewer() } else scope.launch(Dispatchers.IO) { removeOld() }
        }
        ok
    }

    private suspend fun fetchCore() {
        versions.refresh()
        val p = current()
        downloadCore(p.first) { f -> scope.launch { if (state is State.Loading) state = State.Loading(f) } }
        install(p)
        remember(p)
    }

    private suspend fun install(p: Pair<String, String>) {
        val next = withContext(Dispatchers.Default) { DictIndex.parse(coreFile(p.first).readBytes()).withAi(aiEntries) }
        pair = p
        index = next
    }

    private fun remember(p: Pair<String, String>) = prefs.edit { putString("dict_pair", "${p.first}|${p.second}") }

    private suspend fun downloadCore(v: String, onProgress: (Float?) -> Unit = {}) {
        if (coreFile(v).exists()) return
        val tmp = File(dir, "core-$v.part")
        http.download("${AppConfig.SITE}/core.bin?v=$v", onProgress) { input -> tmp.outputStream().use { unzip(input).copyTo(it) } }
        withContext(Dispatchers.Default) { DictIndex.parse(tmp.readBytes()) } // never keep a file that can't be read
        if (!tmp.renameTo(coreFile(v))) throw IOException("rename")
    }

    private suspend fun downloadDefs(v: String, onProgress: (Float?) -> Unit = {}) {
        if (defsFile(v).exists() && rowsFile(v).exists()) return
        val tmp = File(dir, "defs-$v.part")
        val at = http.download("${AppConfig.SITE}/defs.bin?v=$v", onProgress) { input -> tmp.outputStream().buffered(1 shl 16).use { indexJsonArray(unzip(input), it) } }
        withContext(Dispatchers.IO) {
            val rowsTmp = File(dir, "defs-$v.rowspart")
            DataOutputStream(rowsTmp.outputStream().buffered(1 shl 16)).use { o -> o.writeInt(at.size); at.forEach(o::writeInt) }
            if (!rowsTmp.renameTo(rowsFile(v)) || !tmp.renameTo(defsFile(v))) throw IOException("rename")
        }
    }

    private suspend fun open(v: String, expected: Int): Rows = withContext(Dispatchers.IO) {
        val at = DataInputStream(rowsFile(v).inputStream().buffered(1 shl 16)).use { d -> IntArray(d.readInt()) { d.readInt() } }
        if (at.size - 1 != expected) { defsFile(v).delete(); rowsFile(v).delete(); throw IOException("version mismatch: ${at.size - 1} definitions for $expected words") }
        Rows(RandomAccessFile(defsFile(v), "r"), at)
    }

    /** Definitions for the loaded index. If the site has moved on meanwhile, index and definitions are renewed together. */
    suspend fun ensureDefinitions(onProgress: (Float?) -> Unit = {}) {
        if (!ensureCore()) throw IOException("no index")
        defsLock.withLock {
            if (rows != null) return
            var p = pair!!
            if (!defsFile(p.second).exists() || !rowsFile(p.second).exists()) {
                versions.refresh(0)
                val now = current()
                if (now != p) { downloadCore(now.first); install(now); p = now }
                downloadDefs(p.second, onProgress)
                remember(p)
            }
            rows = open(p.second, index!!.coreSize)
            hasDefinitions = true
        }
    }

    suspend fun definition(e: Headword): DefRow {
        index?.aiDefinition(e)?.let { return DefRow(it, emptyMap()) }
        ensureDefinitions()
        // The index may have been renewed just now; look the word up again.
        val now = index!!.entry(e.word) ?: throw IOException("word gone")
        return withContext(Dispatchers.IO) { DefRow.parse(rows!!.read(now.id)) }
    }

    /** A newer dictionary is fetched quietly and used from the next start on. */
    private suspend fun fetchNewer() {
        if (!versions.refresh()) return
        val now = current(); val p = pair ?: return
        if (now == p || now.first == "0") { withContext(Dispatchers.IO) { removeOld() }; return }
        attempt {
            downloadCore(now.first)
            if (defsFile(p.second).exists()) downloadDefs(now.second)
            remember(now)
        }.onFailure { Log.w(TAG, "update: $it") }
    }

    private fun removeOld() {
        val p = pair ?: return
        val keep = setOf(coreFile(p.first).name, defsFile(p.second).name, rowsFile(p.second).name)
        dir.listFiles()?.filter { it.isFile && (it.name.startsWith("core-") || it.name.startsWith("defs-")) && it.name !in keep && !it.name.endsWith("part") }?.forEach { it.delete() }
    }

    private suspend fun loadAiEntries() {
        val cache = File(dir, "entries.json")
        val text = attempt { http.getText("${AppConfig.WORKER}/entries") }.onSuccess { attempt { withContext(Dispatchers.IO) { cache.writeText(it) } } }
            .getOrElse { attempt { withContext(Dispatchers.IO) { cache.readText() } }.getOrNull() } ?: return
        addAi(withContext(Dispatchers.Default) { AiEntry.parseList(text) })
    }

    suspend fun addAi(list: List<AiEntry>) {
        if (list.isEmpty()) return
        aiEntries = aiEntries + list
        val base = index ?: return
        val next = withContext(Dispatchers.Default) { base.withAi(list) }
        if (index === base) index = next else index = index!!.withAi(list)
    }

    /** Result of a request for a missing word: opens the book's own entry if it was only spelled differently. */
    suspend fun addCreated(entry: AiEntry, asked: String): Headword? {
        val own = index?.entry(entry.word)
        if (own != null && !own.ai) return own
        addAi(listOf(entry))
        index = index?.withAlias(asked.trim(), entry.word)
        return index?.entry(entry.word)
    }

    fun recordRecent(word: String) {
        recent = (listOf(word) + recent.filter { it != word }).take(12)
        prefs.edit { putString("dict_recent", recent.joinToString("\n")) }
    }

    companion object {
        private const val TAG = "Dictionary"

        /** The files are gzip; a server that already unpacked one is fine too. */
        fun unzip(input: InputStream): InputStream {
            val p = PushbackInputStream(input, 2)
            val a = p.read(); val b = p.read()
            if (b >= 0) p.unread(b)
            if (a >= 0) p.unread(a)
            return if (a == 0x1f && b == 0x8b) GZIPInputStream(p, 1 shl 16) else p
        }
    }
}
