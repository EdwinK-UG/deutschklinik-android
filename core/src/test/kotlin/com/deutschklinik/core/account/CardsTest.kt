package com.deutschklinik.core.account

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The schedule of the flashcards, compared with the website's own functions (`tools/study-parity.cjs`). */
class CardsTest {
    private val parity = Json.parseToJsonElement(javaClass.getResource("/study-parity.json")!!.readText()).jsonObject
    private val now = 1_700_000_000_000L

    @Test fun `answers move a card exactly as on the website`() {
        var checked = 0
        for ((n, steps) in parity.getValue("cards").jsonArray.withIndex()) {
            var c = Cards.new(now)
            for ((k, s) in steps.jsonArray.withIndex()) {
                val want = s.jsonArray.map { it.jsonPrimitive }; val g = Cards.Grade.entries[want[0].int]; val at = "card $n, answer $k ($g)"
                assertEquals(at, want[1].content, Cards.label(c, g, now)); c = Cards.grade(c, g, now)
                fun num(key: String) = c.getValue(key).jsonPrimitive.double
                assertEquals(at, want[2].content, Cards.state(c)); assertEquals(at, want[3].double, num("ef"), 1e-8)
                listOf("iv", "reps", "lapses", "step").forEachIndexed { i, key -> assertEquals("$at $key", want[4 + i].double, num(key), 0.0) }
                assertEquals(at, want[8].long, Cards.due(c) - now); checked++
            }
        }
        assertEquals(480, checked)
    }

    @Test fun `fields the app does not know stay on the card`() {
        val c = Cards.new(now, mapOf("vocabulary" to JsonObject(mapOf("id" to JsonPrimitive("x1"))), "later" to JsonPrimitive(true)))
        val after = Cards.grade(Cards.grade(c, Cards.Grade.Good, now), Cards.Grade.Easy, now)
        assertEquals("x1", after.getValue("vocabulary").jsonObject.getValue("id").jsonPrimitive.content); assertEquals(JsonPrimitive(true), after["later"])
    }

    @Test fun `a session offers learning first, then repeating, then twenty new cards`() {
        fun card(state: String, due: Long) = JsonObject(Cards.new(now) + mapOf("state" to JsonPrimitive(state), "due" to JsonPrimitive(due)))
        val cards = buildMap {
            repeat(25) { put("neu$it", Cards.new(now)) }
            put("spaeter", card("review", now + 1)); put("faellig", card("review", now)); put("lernt", card("learning", now - 5)); put("gleich", card("learning", now + 60_000)); put("kaputt", JsonPrimitive("?"))
        }
        val q = Cards.queue(JsonObject(mapOf("name" to JsonPrimitive("Test"), "cards" to JsonObject(cards))), now)
        assertEquals(20, q.new.size); assertEquals(listOf("lernt"), q.learning); assertEquals(listOf("faellig"), q.review); assertEquals("lernt", q.all.first()); assertEquals("faellig", q.all[1]); assertEquals(22, q.size)
    }

    @Test fun `damaged lists and decks are readable`() {
        val broken = JsonObject(mapOf("name" to JsonPrimitive(3), "words" to JsonPrimitive("no list"), "cards" to JsonArray(emptyList())))
        assertTrue(Cards.words(broken).isEmpty()); assertTrue(Cards.cards(broken).isEmpty()); assertEquals("3", Cards.name(broken)); assertEquals(0, Cards.queue(broken, now).size)
    }
}
