package com.deutschklinik.core.vocabulary

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The small word helpers of the vocabulary pages, compared with the website's own (`tools/study-parity.cjs`). */
class TopicTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val parity = json.parseToJsonElement(javaClass.getResource("/study-parity.json")!!.readText()).jsonObject

    @Test fun `forms, plural and marked words are the website's`() {
        val said = parity.getValue("said").jsonArray.map { it.jsonPrimitive.content }
        for (x in parity.getValue("topic").jsonArray.map { it.jsonObject }) {
            val w = json.decodeFromJsonElement(TopicWord.serializer(), x.getValue("word")); fun text(k: String) = x.getValue(k).jsonPrimitive.content
            assertEquals(w.w, text("line"), w.line); assertEquals(w.w, text("plural"), w.plural)
            assertEquals(w.w, x.getValue("forms").jsonArray.map { it.jsonPrimitive.content }, w.forms.sorted())
            said.forEachIndexed { i, s -> assertEquals("${w.w}: $s", x.getValue("marked").jsonArray[i].jsonPrimitive.content, w.mark(s).joinToString("") { (t, on) -> if (on) "[$t]" else t }) }
        }
    }

    @Test fun `typed answers of a C1 round are checked like the website's`() {
        for (x in parity.getValue("answers").jsonArray.map { it.jsonObject }) {
            val a = x.getValue("ans").jsonPrimitive.content; val given = x.getValue("given").jsonPrimitive.content
            assertEquals(x.getValue("norm").jsonPrimitive.content, WorldQuestion.norm(a))
            assertEquals("$a / $given", x.getValue("right").jsonPrimitive.boolean, WorldQuestion(t = "text", p = "", ans = listOf("ganz anders", a), wordId = "w").right(given))
        }
        val mc = WorldQuestion(t = "mc", p = "", o = listOf("a", "b"), c = 1, wordId = "w"); assertTrue(mc.right("1")); assertFalse(mc.right("0")); assertFalse(mc.right("")); assertEquals("b", mc.solution)
    }

    @Test fun `a row of the word list finds its word with or without the article`() {
        val t = Topic(n = 1, words = listOf(TopicWord("Tisch", ar = "der"), TopicWord("das Beste")))
        assertEquals("Tisch", t.entry("der Tisch")?.w); assertEquals("Tisch", t.entry("Tisch")?.w); assertEquals("das Beste", t.entry("das Beste")?.w); assertEquals(null, t.entry("Stuhl"))
    }
}
