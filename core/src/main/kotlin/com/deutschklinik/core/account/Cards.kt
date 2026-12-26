package com.deutschklinik.core.account

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Word lists and flashcards in the website's own shape (`lists`, `decks` in `user_data`), and its schedule for repeating
 * cards (SM-2, `index.html`: `grade()`, `dueQueue()`, `nextIvLabel()`). Fields this app does not know stay as they are.
 */
object Cards {
    const val MINUTE = 60_000L
    const val DAY = 86_400_000L
    private val LEARN = longArrayOf(1, 10)                       // minutes

    enum class Grade { Again, Hard, Good, Easy }

    fun new(now: Long, extra: Map<String, JsonElement> = emptyMap()) = JsonObject(mapOf(
        "state" to JsonPrimitive("new"), "ef" to JsonPrimitive(2.5), "iv" to JsonPrimitive(0), "reps" to JsonPrimitive(0),
        "lapses" to JsonPrimitive(0), "step" to JsonPrimitive(0), "due" to JsonPrimitive(now)) + extra)

    fun state(c: JsonObject) = c.text("state") ?: "new"
    fun due(c: JsonObject) = c.num("due")?.toLong() ?: 0L

    /** The card after an answer. */
    fun grade(c: JsonObject, g: Grade, now: Long): JsonObject {
        var state = state(c); var ef = c.num("ef") ?: 2.5; var iv = c.num("iv") ?: 0.0; var reps = c.num("reps") ?: 0.0
        var lapses = c.num("lapses") ?: 0.0; var step = c.num("step")?.toInt() ?: 0; val due: Long
        if (state == "new" || state == "learning") when (g) {
            Grade.Again -> { state = "learning"; step = 0; due = now + LEARN[0] * MINUTE }
            Grade.Hard -> { state = "learning"; due = now + js((LEARN.getOrNull(step) ?: 5L) * 0.6 + 2) * MINUTE }
            Grade.Good -> if (step >= LEARN.size - 1) { state = "review"; reps = 1.0; iv = 1.0; due = now + DAY } else { step++; state = "learning"; due = now + LEARN[max(0, step)] * MINUTE }
            Grade.Easy -> { state = "review"; reps = 1.0; iv = 4.0; ef = min(2.6, ef); due = now + 4 * DAY }
        } else if (g == Grade.Again) {
            lapses++; reps = 0.0; state = "learning"; step = 0; ef = max(1.3, ef - 0.2); iv = 0.0; due = now + LEARN[0] * MINUTE
        } else {
            val q = when (g) { Grade.Hard -> 3; Grade.Good -> 4; else -> 5 }
            ef = max(1.3, ef + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02)))
            iv = max(1.0, js(when (g) { Grade.Hard -> iv * 1.2; Grade.Good -> iv * ef; else -> iv * ef * 1.3 }).toDouble())
            reps++; due = now + (iv * DAY).toLong()
        }
        return JsonObject(c + mapOf("state" to JsonPrimitive(state), "ef" to JsonPrimitive(ef), "iv" to whole(iv), "reps" to whole(reps),
            "lapses" to whole(lapses), "step" to JsonPrimitive(step), "due" to JsonPrimitive(due)))
    }

    /** When the card would come back: "<1 Min", "6 Min", "1 T". */
    fun label(c: JsonObject, g: Grade, now: Long): String {
        val d = (due(grade(c, g, now)) - now).toDouble()
        return when {
            d < MINUTE -> "<1 Min"
            d < 60 * MINUTE -> "${js(d / MINUTE)} Min"
            d < DAY -> "${js(d / (60 * MINUTE))} Std"
            else -> "${js(d / DAY)} T"
        }
    }

    /** What is waiting in a deck: new cards (at most [limit] at a time), cards being learned, cards to repeat. */
    class Queue(val new: List<String>, val learning: List<String>, val review: List<String>) {
        val all: List<String> get() = learning + review + new
        val size: Int get() = new.size + learning.size + review.size
    }

    fun queue(deck: JsonObject, now: Long, limit: Int = 20): Queue {
        val nw = ArrayList<String>(); val lr = ArrayList<String>(); val rv = ArrayList<String>()
        for ((w, v) in cards(deck)) { val c = v as? JsonObject ?: continue
            when { state(c) == "new" -> nw.add(w); due(c) <= now -> (if (state(c) == "learning") lr else rv).add(w) } }
        return Queue(nw.take(limit), lr, rv)
    }

    fun cards(deck: JsonObject): JsonObject = deck["cards"] as? JsonObject ?: JsonObject(emptyMap())
    fun name(x: JsonObject): String = x.text("name").orEmpty()
    fun words(list: JsonObject): List<String> = (list["words"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

    private fun JsonObject.text(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.num(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.booleanOrNull == null }?.doubleOrNull
    /** `Math.round`. */
    private fun js(x: Double): Long = floor(x + 0.5).toLong()
    private fun whole(x: Double) = if (x == floor(x)) JsonPrimitive(x.toLong()) else JsonPrimitive(x)
}
