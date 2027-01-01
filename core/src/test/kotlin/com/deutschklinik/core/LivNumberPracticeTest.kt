package com.deutschklinik.core

import com.deutschklinik.core.grammar.LivNumberPractice
import kotlinx.serialization.json.*
import com.deutschklinik.core.grammar.LivNumberPractice.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LivNumberPracticeTest {
    @Test fun directionAndTransfer() {
        val fixture = Json.parseToJsonElement(javaClass.getResource("/liv-number-v1.json")!!.readText()).jsonObject
        assertEquals(fixture.getValue("probes").jsonArray.map { it.jsonPrimitive.content }, LivNumberPractice.probes.map { it.id })
        for (row in fixture.getValue("cases").jsonArray.map { it.jsonObject }) for (alternate in listOf(true, false)) {
            val bits = row.getValue("picks").jsonPrimitive.content
            val expected = row.getValue("focus").jsonPrimitive.contentOrNull
            var session = LivNumberPractice(alternate).advance()
            for ((item, bit) in LivNumberPractice.probes.zip(bits.toList())) {
                assertEquals(session, session.answer(item.id, ""))
                session = session.answer(item.id, if (bit == '0') "ist" else "sind")
                assertEquals(session, session.answer(item.id, if (bit == '0') "sind" else "ist"))
            }
            assertEquals(expected, session.focus?.name?.lowercase())
            if (expected == null) {
                assertEquals(Phase.Summary, session.phase)
                continue
            }
            assertEquals(Phase.Offer, session.phase)
            session = session.advance()
            assertEquals(Phase.Compare, session.phase)
            assertEquals(row.getValue("counts").jsonArray.map { it.jsonPrimitive.int }, session.counts)
            session = session.advance()
            assertEquals(Phase.Transfer, session.phase)
            assertEquals(listOf(alternate, !alternate), session.checks.map { it.plural })
            for (item in session.checks) session = session.answer(item.id, item.verb)
            assertEquals(6, session.first.size)
            assertEquals(Phase.Summary, session.phase)
            assertEquals(expected, session.focus?.name?.lowercase())
            assertEquals(session, session.advance())
        }
    }

    @Test fun dismissalAndNewSession() {
        val session = LivNumberPractice().advance().dismiss().answer("book", "sind").advance()
        assertEquals(Phase.Dismissed, session.phase)
        assertTrue(session.first.isEmpty())
        assertEquals(Phase.Ready, LivNumberPractice().phase)
    }
}
