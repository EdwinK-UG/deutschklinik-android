package com.deutschklinik.core.grammar

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where a learner stopped: chapter, and an exercise (`ue-…`) or section (`grs-…`) in it. */
@Serializable
data class Place(val ch: Int, val part: String? = null, val at: Long = 0, val dirty: Boolean = false) {
    val valid: Boolean get() = part == null || PART.matches(part)
    companion object { val PART = Regex("^(ue-[A-Za-z0-9_-]{1,40}|grs-[a-z])$") }
}

interface PlaceServer {
    suspend fun get(user: String): Place?
    suspend fun put(user: String, place: Place)
}

/** "Weitermachen" (`learner_places`): the newest place wins between this device, the website and the iPhone app. */
class Places(private val server: PlaceServer, private val files: UserFiles, private val now: () -> Long) {
    var user: String? = null; private set
    private var local: Place? = null
    private var remote: Place? = null

    val current: Place? get() = listOfNotNull(local, remote).maxByOrNull { it.at }
    val waiting: Boolean get() = user != null && local?.dirty == true

    private fun load(u: String?) = files.read(u)?.let { try { Json.decodeFromString(Place.serializer(), it) } catch (_: Exception) { null } }?.takeIf { it.valid }
    private fun keep(p: Place) { local = p; files.write(user, Json.encodeToString(Place.serializer(), p)) }

    fun open(next: String?) { user = next; remote = null; local = load(next) }

    /** True when there is something new to send. */
    fun note(ch: Int, part: String? = null): Boolean {
        val prev = current; val t = now()
        val p = part?.takeIf(Place.PART::matches) ?: prev?.part?.takeIf { prev.ch == ch }   // reopening the chapter keeps the exercise
        if (prev != null && prev.ch == ch && prev.part == p && t - prev.at < 60_000) return false
        keep(Place(ch, p, t, dirty = user != null))
        return user != null
    }

    /** False when it has to be tried again later. */
    suspend fun push(): Boolean {
        val u = user ?: return true; val p = local?.takeIf { it.dirty } ?: return true
        try { server.put(u, p) } catch (e: ServerProblem) { return user != u }
        if (user == u && local == p) keep(p.copy(dirty = false))
        return true
    }

    suspend fun pull() {
        val u = user ?: return
        val r = try { server.get(u) } catch (e: ServerProblem) { return }
        if (user != u) return
        remote = r?.takeIf { it.valid }
        // A place from before signing in on this device, newer than the account's, becomes the account's.
        val guest = load(null) ?: return
        if (guest.at > (current?.at ?: 0)) keep(guest.copy(dirty = true))
        files.delete(null)
    }
}
