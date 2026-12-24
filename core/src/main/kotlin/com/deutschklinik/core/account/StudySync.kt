package com.deutschklinik.core.account

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** An answer the server gave that isn't success; [status] 0 means it could not be reached. */
class ServerRefused(val status: Int, val code: String?, message: String) : Exception(message)

class StudyRow(val revision: Long, val value: JsonObject)

/** The account's row in `user_data`. */
interface StudyServer {
    suspend fun read(user: String): StudyRow?
    /** For a database without `revision`: read only. */
    suspend fun readOld(user: String): JsonObject
    /** Writes only over [revision]; null when another device has saved in between. */
    suspend fun update(user: String, revision: Long, value: JsonObject): Long?
    /** Creates the first row; refuses with code 23505 when there is one already. */
    suspend fun insert(user: String, value: JsonObject): Long?
}

/** What survives a stop of the app: the data, the last copy the server confirmed, and whether edits wait. */
@Serializable
data class StudyRecord(val data: JsonObject, val base: JsonObject? = null, val revision: Long = 0, val dirty: Boolean = false, val conflicts: List<String> = emptyList())

interface StudyCache {
    fun load(user: String): StudyRecord?
    /** False when the device could not store it. */
    fun save(user: String, record: StudyRecord): Boolean
    fun remove(user: String)
}

/**
 * Lists, cards and preferences of the signed-in account (`index.html:1754-1876`). Every edit is stored on the device
 * first. One upload runs at a time, writes only over the revision it was merged with, and nothing is uploaded while
 * a conflict waits for the learner. All calls come from one thread.
 */
class StudySync(private val server: StudyServer, private val cache: StudyCache, private val scope: CoroutineScope, private val delays: Delays = Delays(), private val changed: () -> Unit = {}) {
    class Delays(val afterEdit: Long = 600, val afterSuccess: Long = 300, val afterFailure: Long = 15_000)

    var user: String? = null; private set
    var data: JsonObject = StudyMerge.EMPTY; private set
    var base: JsonObject? = null; private set
    var revision = 0L; private set
    var dirty = false; private set
    var failed = false; private set
    var offline = false; private set
    var busy = false; private set
    var conflicts: List<String> = emptyList(); private set

    private var generation = 0
    private var running: Job? = null
    private var timer: Job? = null

    private fun store(): Boolean = user?.let { cache.save(it, StudyRecord(data, base, revision, dirty, conflicts)) } ?: false

    /** Shows what the device has at once, then reconciles with the server. */
    suspend fun start(account: String) {
        end()
        val gen = generation
        user = account
        val c = cache.load(account)
        if (c != null) { data = StudyMerge.study(c.data); base = c.base; revision = c.revision; dirty = c.dirty; conflicts = c.conflicts }
        val shown = data
        busy = true; changed()
        val row = try { server.read(account) } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (gen != generation) return
            failed = true; offline = (e as? ServerRefused)?.status == 0; busy = false
            if (c == null && e is ServerRefused && (e.status == 400 || e.code == "42703")) readOld(account, gen)
            if (gen != generation) return
            if (dirty) retry(delays.afterFailure)
            changed(); return
        }
        if (gen != generation) return
        val remote = StudyMerge.study(row?.value)
        if (!dirty) { data = remote; base = remote; revision = row?.revision ?: 0 }
        // Without a confirmed copy: keep both sides, or ask where they differ.
        else if (base == null) base = if (c?.dirty == true) StudyMerge.EMPTY else shown
        busy = false; failed = false; offline = false
        store(); changed()
        if (dirty) push(recheck = true)
    }

    private suspend fun readOld(account: String, gen: Int) {
        val old = try { server.readOld(account) } catch (e: Exception) { if (e is CancellationException) throw e; return }
        if (gen != generation || dirty) return
        data = StudyMerge.study(old); base = data; store()
    }

    /** An edit on this device; [key] is `lists`, `decks` or `prefs`. */
    fun edit(key: String, value: JsonObject) = edit(mapOf(key to value))

    fun edit(parts: Map<String, JsonElement>): Boolean {
        if (user == null) return false
        data = JsonObject(data + parts); dirty = true
        val kept = store()
        changed()
        retry(delays.afterEdit)
        return kept
    }

    private fun retry(after: Long) {
        timer?.cancel()
        timer = scope.launch { delay(after); timer = null; push() }
    }

    /** Uploads waiting edits. [choice] answers a conflict. */
    suspend fun push(choice: MergeChoice? = null, recheck: Boolean = false) {
        if (user == null) return
        running?.let { it.join(); if (choice == null) return }
        if (user == null || !dirty || conflicts.isNotEmpty() && choice == null && !recheck) return
        val gen = generation
        timer?.cancel(); timer = null
        busy = true; changed()
        val job = scope.launch {
            try { flush(choice, gen) } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (gen == generation) { failed = true; offline = (e as? ServerRefused)?.status == 0 }
            }
            if (gen != generation) return@launch
            running = null; busy = false
            store(); changed()
            if (dirty && conflicts.isEmpty()) retry(if (failed) delays.afterFailure else delays.afterSuccess)
        }
        running = if (job.isActive) job else null
        job.join()
    }

    private suspend fun flush(choice: MergeChoice?, gen: Int) {
        val account = user ?: return
        val sent = data; val from = base ?: StudyMerge.EMPTY
        // Another device may save between the read and the write; then merge again.
        repeat(3) {
            val row = server.read(account)
            if (gen != generation) return
            val merged = StudyMerge.merge(from, sent, StudyMerge.study(row?.value), choice)
            if (merged.conflicts.isNotEmpty() && choice == null) { conflicts = merged.conflicts; failed = false; offline = false; return }
            val saved = try {
                if (row != null) server.update(account, row.revision, merged.value) else server.insert(account, merged.value)
            } catch (e: ServerRefused) { if (e.code == "23505") null else throw e }
            if (gen != generation) return
            if (saved == null) return@repeat
            // Edits made during the upload go on top of what the server has now.
            val now = data
            base = merged.value
            data = StudyMerge.merge(sent, now, merged.value, MergeChoice.Local).value
            revision = saved; dirty = !StudyMerge.same(now, sent); failed = false; offline = false; conflicts = emptyList()
            store()
            return
        }
        throw ServerRefused(409, "sync_busy", "Another device is saving")
    }

    /** Back in front: fetch what other devices changed, unless something waits here. */
    suspend fun refresh() {
        val account = user ?: return
        if (dirty) { if (conflicts.isEmpty()) push(); return }
        if (running != null || timer != null) return
        val gen = generation
        val row = try { server.read(account) } catch (e: Exception) { if (e is CancellationException) throw e; return }
        if (gen != generation || dirty || running != null || timer != null) return
        val remote = StudyMerge.study(row?.value)
        base = remote; revision = row?.revision ?: 0; failed = false; offline = false
        if (!StudyMerge.same(data, remote)) data = remote
        store(); changed()
    }

    /** Uploads at once what still waits; true when nothing is left only on this device. */
    suspend fun settle(): Boolean {
        if (dirty || running != null) push()
        return !dirty
    }

    /** Before signing out with waiting edits: are they safely stored on the device? */
    fun keep(): Boolean = store()

    /** Leaves the account. Waiting edits stay on the device for its next sign-in; everything else goes. */
    fun end(forget: Boolean = false) {
        user?.let { if (dirty && !forget) store() else cache.remove(it) }
        generation++
        timer?.cancel(); timer = null; running = null
        user = null; data = StudyMerge.EMPTY; base = null; revision = 0
        dirty = false; failed = false; offline = false; busy = false; conflicts = emptyList()
        changed()
    }
}
