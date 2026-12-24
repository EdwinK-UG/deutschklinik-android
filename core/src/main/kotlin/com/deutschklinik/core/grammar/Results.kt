package com.deutschklinik.core.grammar

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The table `grammar_results`. */
interface ResultsServer {
    /** Saves attempts; one that is already there is left alone. */
    suspend fun send(user: String, rows: List<Attempt>)
    /** The next rows after row number [after], in order; empty at the end. */
    suspend fun page(user: String, after: Long): List<Pair<Long, Attempt>>
}

/** Small files on the device, one set per account; `null` is the visitor. */
interface UserFiles {
    fun read(user: String?): String?
    fun write(user: String?, text: String): Boolean
    fun delete(user: String?)
}

/**
 * Every answered exercise. An attempt is written to the device first and sent afterwards; it stays marked as unsent
 * until the server has it, also when the app is closed in between. Each account has its own file.
 */
class Results(private val server: ResultsServer, private val files: UserFiles, private val now: () -> Long, private val newId: () -> String) {
    @Serializable private data class Saved(val mine: List<Attempt> = emptyList(), val server: List<Attempt> = emptyList(), val after: Long = 0)

    var user: String? = null; private set
    private var mine: List<Attempt> = emptyList()
    private var remote: List<Attempt> = emptyList()
    private var after = 0L
    /** The first look at the server after opening an account reads everything, later ones only what is new. */
    private var complete = false
    private var bestCache: Map<String, Attempt>? = null
    private val sending = Mutex(); private val pulling = Mutex()

    /** The last exchange with the server failed. */
    var failed = false; private set
    /** The device could not store the results (memory full): they live only as long as the app does. */
    var unsaved = false; private set

    val waiting: Int get() = mine.count { !it.sent }

    val attempts: List<Attempt> get() {
        val keys = remote.mapTo(HashSet()) { it.key }; val old = remote.mapTo(HashSet()) { it.legacyKey }
        return remote + mine.filter { it.key !in keys && (it.aid.isNotEmpty() || it.legacyKey !in old) }
    }

    fun best(ch: Int, ex: String): Attempt? {
        val b = bestCache ?: HashMap<String, Attempt>().also { m -> for (a in attempts) { val k = "${a.ch}/${a.ex}"; val p = m[k]; if (p == null || a.ratio > p.ratio) m[k] = a }; bestCache = m }
        return b["$ch/$ex"]
    }

    private fun load(u: String?): Saved = files.read(u)?.let { try { json.decodeFromString(Saved.serializer(), it) } catch (_: Exception) { null } } ?: Saved()

    private fun save(): Boolean {
        val done = mine.filter { it.sent }.takeLast(KEEP); val open = mine.filter { !it.sent }
        mine = done + open; bestCache = null
        val ok = files.write(user, json.encodeToString(Saved.serializer(), Saved(mine, remote, after)))
        unsaved = !ok
        return ok
    }

    /** Switches to an account (or to the visitor). What was practised before signing in goes along into the account. */
    fun open(next: String?) {
        user = next; failed = false; complete = false; bestCache = null
        val s = load(next); mine = s.mine.distinctBy { it.key }; remote = s.server; after = s.after
        if (next == null) return
        val guest = load(null).mine; if (guest.isEmpty()) return
        val have = mine.mapTo(HashSet()) { it.key }
        mine = mine + guest.filter { it.key !in have }.map { it.copy(aid = it.aid.ifEmpty(newId), uid = next, sent = false) }
        if (save()) files.delete(null)
    }

    fun forget(gone: String) { files.delete(gone); if (user == gone) open(null) }

    fun record(ch: Int, ex: String, score: Int, total: Int, passed: Boolean, given: List<String>): Attempt =
        Attempt(newId(), user, ch, ex, score, total, passed, now(), given).also { mine = mine + it; save() }

    /** Sends up to 100 waiting attempts. True when more are waiting. */
    suspend fun send(): Boolean = sending.withLock {
        val u = user ?: return false
        val batch = mine.filter { !it.sent }.take(100); if (batch.isEmpty()) return false
        try { server.send(u, batch) } catch (e: ServerProblem) { if (user == u) failed = true; return false }
        if (user != u) {                                         // signed out meanwhile: note it in that account's file
            if (files.read(u) == null) return false              // that account was deleted: nothing of it comes back
            val s = load(u); val ids = batch.mapTo(HashSet()) { it.key }
            files.write(u, json.encodeToString(Saved.serializer(), s.copy(mine = s.mine.map { if (it.key in ids) it.copy(sent = true) else it })))
            return false
        }
        val ids = batch.mapTo(HashSet()) { it.key }
        mine = mine.map { if (it.key in ids) it.copy(sent = true) else it }
        failed = false; save()
        mine.any { !it.sent }
    }

    /** Before signing out: sends everything. False when something still waits. */
    suspend fun settle(): Boolean { while (send()) { /* the next hundred */ }; return waiting == 0 }

    /** Reads what other devices saved. False when the server can't be reached. */
    suspend fun pull(): Boolean = pulling.withLock {
        val u = user ?: return true
        val whole = !complete; var from = if (whole) 0L else after; val got = ArrayList<Attempt>()
        try {
            while (true) {
                val p = server.page(u, from); if (user != u) return true
                if (p.isEmpty()) break
                from = p.maxOf { it.first }; p.mapTo(got) { it.second.copy(uid = u, sent = true, ans = null) }
            }
        } catch (e: ServerProblem) { if (user == u) failed = true; return false }
        failed = false
        if (whole || got.isNotEmpty()) { remote = (if (whole) got else remote + got).distinctBy { it.key }; after = from; complete = true; save() }
        true
    }

    companion object {
        private const val KEEP = 2000
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    }
}

/** No connection, or the server refused. */
class ServerProblem(message: String?, cause: Throwable? = null) : Exception(message, cause)
