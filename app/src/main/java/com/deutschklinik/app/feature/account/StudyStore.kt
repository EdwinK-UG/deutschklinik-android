package com.deutschklinik.app.feature.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.deutschklinik.app.data.AtomicStore
import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.net.Supabase
import com.deutschklinik.app.net.json
import com.deutschklinik.app.net.long
import com.deutschklinik.app.net.rows
import com.deutschklinik.core.account.MergeChoice
import com.deutschklinik.core.account.StudyCache
import com.deutschklinik.core.account.StudyMerge
import com.deutschklinik.core.account.StudyRecord
import com.deutschklinik.core.account.StudyRow
import com.deutschklinik.core.account.StudyServer
import com.deutschklinik.core.account.StudySync
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonObject
import java.io.IOException

/** Where one account's files live; everything of an account is inside, so it can be removed completely. */
fun accountDir(user: String): String = "accounts/" + user.filter { it.isLetterOrDigit() || it == '-' }.ifEmpty { "unknown" }

/** `user_data`, reached with the current account's token. */
class UserDataTable(private val api: Supabase, private val authed: suspend (suspend (String) -> Any?) -> Any?) : StudyServer {
    private suspend fun rows(path: String, method: String = "GET", body: JsonObject? = null): List<JsonObject> {
        var out: List<JsonObject> = emptyList()
        authed { token -> out = api.call("/rest/v1/user_data?$path", method, body, token, if (body != null) mapOf("Prefer" to "return=representation") else emptyMap()).rows(); null }
        return out
    }
    override suspend fun read(user: String) = rows("select=revision,lists,decks,prefs&user_id=eq.$user").firstOrNull()?.let { StudyRow(it.long("revision") ?: 0, it) }
    override suspend fun readOld(user: String) = rows("select=*&user_id=eq.$user").firstOrNull() ?: StudyMerge.EMPTY
    override suspend fun update(user: String, revision: Long, value: JsonObject) = rows("select=revision&user_id=eq.$user&revision=eq.$revision", "PATCH", value).firstOrNull()?.long("revision")
    override suspend fun insert(user: String, value: JsonObject) = rows("select=revision", "POST", JsonObject(json("user_id" to user) + value)).firstOrNull()?.long("revision")
}

private class FileStudyCache(private val files: AtomicStore) : StudyCache {
    private fun name(user: String) = accountDir(user) + "/study.json"
    override fun load(user: String): StudyRecord? = files.readText(name(user))?.let { try { AppJson.decodeFromString(StudyRecord.serializer(), it) } catch (_: Exception) { null } }
    override fun save(user: String, record: StudyRecord) = try { files.writeText(name(user), AppJson.encodeToString(StudyRecord.serializer(), record)); true } catch (_: IOException) { false }
    override fun remove(user: String) = files.delete(name(user))
}

/** Lists, cards and preferences: the account's while signed in, else the ones kept on this device for guests. */
class StudyStore(private val files: AtomicStore, server: StudyServer, scope: CoroutineScope) {
    enum class Status { Guest, Saved, Saving, Offline, Failed, Conflict }

    private var guest = files.readText(GUEST)?.let { try { StudyMerge.study(AppJson.parseToJsonElement(it) as? JsonObject) } catch (_: Exception) { null } } ?: StudyMerge.EMPTY
    val sync = StudySync(server, FileStudyCache(files), scope) { mirror() }

    var data by mutableStateOf(guest); private set
    var status by mutableStateOf(Status.Guest); private set
    var conflicts by mutableStateOf(emptyList<String>()); private set
    /** An edit could not be stored on the device. */
    var storageFull by mutableStateOf(false); private set

    val lists: JsonObject get() = data["lists"] as? JsonObject ?: NONE
    val decks: JsonObject get() = data["decks"] as? JsonObject ?: NONE
    val prefs: JsonObject get() = data["prefs"] as? JsonObject ?: NONE

    private fun mirror() {
        val signedIn = sync.user != null
        val next = if (signedIn) sync.data else guest
        if (next !== data) data = next
        conflicts = sync.conflicts
        status = when {
            !signedIn -> Status.Guest
            sync.conflicts.isNotEmpty() -> Status.Conflict
            sync.failed -> if (sync.offline) Status.Offline else Status.Failed
            sync.dirty || sync.busy -> Status.Saving
            else -> Status.Saved
        }
    }

    fun edit(key: String, value: JsonObject) {
        if (sync.user != null) { storageFull = !sync.edit(key, value); return }
        guest = JsonObject(guest + (key to value)); data = guest
        storageFull = !saveGuest()
    }

    private fun saveGuest() = try { files.writeText(GUEST, guest.toString()); true } catch (_: IOException) { false }

    /** Work done without an account that a new sign-in could take along. */
    val hasGuestWork: Boolean get() = listOf("lists", "decks").any { (guest[it] as? JsonObject)?.isNotEmpty() == true }

    /** Copies the guest's lists and cards into the account; they leave the device only once the account has them stored. */
    fun importGuest() {
        if (sync.user == null || !hasGuestWork) return
        val parts = listOf("lists", "decks").associateWith { k -> JsonObject((sync.data[k] as? JsonObject ?: NONE) + (guest[k] as? JsonObject ?: NONE)) }
        if (sync.edit(parts)) { guest = JsonObject(guest + mapOf("lists" to NONE, "decks" to NONE)); saveGuest() } else storageFull = true
    }

    suspend fun resolve(choice: MergeChoice) = sync.push(choice)

    private companion object { const val GUEST = "guest/study.json"; val NONE = JsonObject(emptyMap()) }
}
