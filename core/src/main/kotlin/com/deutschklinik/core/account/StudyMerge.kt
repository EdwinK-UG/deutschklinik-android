package com.deutschklinik.core.account

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

enum class MergeChoice { Local, Server }

/**
 * `mergeStudyData` (`js/study-sync.js`): merges changes since the last acknowledged copy. Only word lists are sets.
 * Different edits to the same field need a choice. A missing key means deleted.
 */
object StudyMerge {
    data class Result(val value: JsonObject, val conflicts: List<String>)

    val EMPTY = JsonObject(mapOf("lists" to JsonObject(emptyMap()), "decks" to JsonObject(emptyMap()), "prefs" to JsonObject(emptyMap())))

    /** `{lists, decks, prefs}` of a database row; a missing column counts as empty. */
    fun study(row: JsonObject?): JsonObject = JsonObject(listOf("lists", "decks", "prefs").associateWith { row?.get(it) as? JsonObject ?: JsonObject(emptyMap()) })

    /** Equal as JavaScript sees it: key order doesn't matter, and `1` equals `1.0`. `null` here means "no such key". */
    fun same(a: JsonElement?, b: JsonElement?): Boolean = when {
        a === b -> true
        a == null || b == null -> false
        a is JsonArray && b is JsonArray -> a.size == b.size && a.indices.all { same(a[it], b[it]) }
        a is JsonObject && b is JsonObject -> a.size == b.size && a.all { (k, v) -> b.containsKey(k) && same(v, b[k]) }
        a is JsonNull || b is JsonNull -> a is JsonNull && b is JsonNull
        a is JsonPrimitive && b is JsonPrimitive -> a.isString == b.isString && (a.content == b.content || !a.isString && a.content.toDoubleOrNull().let { it != null && it == b.content.toDoubleOrNull() })
        else -> false
    }

    fun merge(base: JsonObject, local: JsonObject, server: JsonObject, choice: MergeChoice? = null): Result {
        val conflicts = ArrayList<String>()
        fun walk(old: JsonElement?, here: JsonElement?, there: JsonElement?, path: List<String>): JsonElement? {
            if (same(here, old)) return there
            if (same(there, old) || same(here, there)) return here
            if ((old is JsonObject || old == null) && here is JsonObject && there is JsonObject) {
                val out = LinkedHashMap<String, JsonElement>()
                for (k in here.keys + there.keys) walk((old as? JsonObject)?.get(k), here[k], there[k], path + k)?.let { out[k] = it }
                return JsonObject(out)
            }
            if (path.size == 3 && path[0] == "lists" && path[2] == "words" && old is JsonArray && here is JsonArray && there is JsonArray) {
                val previous = old.toSet(); val left = here.toSet(); val right = there.toSet()
                return JsonArray((right + left).filter { it !in previous || it in left && it in right })
            }
            conflicts.add(path.joinToString(" / "))
            return if (choice == MergeChoice.Server) there else here
        }
        return Result(walk(base, local, server, emptyList()) as JsonObject, conflicts)
    }
}
