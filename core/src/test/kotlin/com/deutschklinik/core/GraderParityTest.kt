package com.deutschklinik.core

import com.deutschklinik.core.grammar.*
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The website's own grader (tools/grader-parity.cjs) and ours must agree on every answer. */
class GraderParityTest {
    private val data = Json.parseToJsonElement(javaClass.getResource("/grader-parity.json")!!.readText()).jsonObject
    private fun JsonObject.flag(k: String) = this[k]?.jsonPrimitive?.booleanOrNull == true
    private fun JsonElement.str() = jsonPrimitive.contentOrNull.orEmpty()
    private fun JsonElement?.strs() = (this as? JsonArray)?.map { it.str() }.orEmpty()

    private fun raw(e: JsonElement): RawItem = if (e is JsonPrimitive) RawItem(str = e.content) else e.jsonObject.let { o ->
        RawItem(q = o["q"]?.str(), pre = o["pre"]?.str(), end = o["end"]?.str(), l = o["l"]?.str(), r = o["r"]?.str(), ok = o["ok"].strs(), tiles = o["tiles"].strs(), options = o["options"].strs())
    }

    private fun answer(kind: ExType, item: Item, a: JsonElement): Answer = when (kind) {
        ExType.fill, ExType.choice, ExType.cases -> Answer.Texts(a.strs())
        ExType.type, ExType.free -> Answer.Text(a.str())
        ExType.order -> Answer.Placed(a.strs(), (item as Item.Order).tiles.size - a.strs().size)
        ExType.match -> Answer.Letter(a.jsonPrimitive.intOrNull)
        ExType.select -> Answer.Picks(a.jsonArray.map { it.jsonPrimitive.int }.toSet())
    }

    @Test fun verdictsAreTheWebsites() {
        val cases = data["cases"]!!.jsonArray
        assertTrue(cases.size > 200)
        for (c in cases.map { it.jsonObject }) {
            val x = c["x"]!!.jsonObject
            val ex = Exercise("t", x["type"]!!.str(), perGap = x.flag("perGap"), commas = x.flag("commas"), apostrophe = x.flag("apostrophe"), strictCase = x.flag("strictCase"), items = x["items"]!!.jsonArray.map(::raw))
            val items = ex.parsed()
            val options = x["_opts"].strs()
            val r = Grader.grade(ex, items, c["given"]!!.jsonArray.mapIndexed { i, a -> answer(ex.kind!!, items[i], a) }, options)
            val w = c["want"]!!.jsonObject
            val label = c.toString()
            assertEquals(label, w["score"]!!.jsonPrimitive.int, r.score)
            assertEquals(label, w["total"]!!.jsonPrimitive.int, r.total)
            assertEquals(label, w.flag("passed"), r.passed)
            w["items"]!!.jsonArray.map { it.jsonObject }.forEachIndexed { i, wi ->
                assertEquals(label, wi.flag("ok"), r.items[i].ok)
                assertEquals(label, wi.flag("ci"), r.items[i].ci)
                assertEquals(label, wi.flag("empty"), r.items[i].empty)
                assertEquals(label, wi["given"]!!.str(), r.items[i].given)
            }
            assertEquals(label, w["solutions"].strs().map { it.trim() }, items.map { Grader.solution(it, options) })
        }
    }

    @Test fun sentencesAreNormalisedAlike() {
        for (n in data["norms"]!!.jsonArray.map { it.jsonArray })
            assertEquals(n.toString(), n[3].str(), Grader.sentenceNorm(n[0].str(), n[1].jsonPrimitive.boolean, n[2].jsonPrimitive.boolean))
    }

    @Test fun markupIsRemovedAlike() {
        for (p in data["plains"]!!.jsonArray.map { it.jsonArray }) assertEquals(p[1].str(), Grader.plain(p[0].str()))
    }
}
