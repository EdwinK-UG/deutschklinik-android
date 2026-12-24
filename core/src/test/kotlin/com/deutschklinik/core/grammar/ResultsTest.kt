package com.deutschklinik.core.grammar

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class Disk : UserFiles {
    val m = HashMap<String?, String>(); var full = false
    override fun read(user: String?) = m[user]
    override fun write(user: String?, text: String): Boolean { if (full) return false; m[user] = text; return true }
    override fun delete(user: String?) { m.remove(user) }
}

private class Table : ResultsServer {
    val rows = ArrayList<Triple<Long, String, Attempt>>(); var down = false; var hold: CompletableDeferred<Unit>? = null; var pages = 0; var cap = 1000
    fun add(user: String, a: Attempt) { if (rows.none { it.second == user && it.third.aid == a.aid }) rows.add(Triple(rows.size + 1L, user, a)) }
    override suspend fun send(user: String, rows: List<Attempt>) { hold?.await(); if (down) throw ServerProblem("down"); rows.forEach { add(user, it) } }
    override suspend fun page(user: String, after: Long): List<Pair<Long, Attempt>> { pages++; if (down) throw ServerProblem("down"); return rows.filter { it.second == user && it.first > after }.take(cap).map { it.first to it.third } }
}

class ResultsTest {
    private val disk = Disk(); private val table = Table(); private var t = 1_000L; private var n = 0
    private fun results(user: String?) = Results(table, disk, { t++ }, { "id-${n++}" }).also { it.open(user) }
    private fun Results.add(score: Int, ex: String = "a") = record(5, ex, score, 10, score >= 7, listOf("x"))

    @Test fun offlineAnswersSurviveARestart() = runTest {
        val r = results("anna"); table.down = true; r.add(8); assertFalse(r.send()); assertTrue(r.failed)
        val again = results("anna"); assertEquals(1, again.waiting); assertEquals(8, again.best(5, "a")?.score)
        table.down = false; again.send(); assertEquals(0, again.waiting); assertEquals(1, table.rows.size)
        again.pull(); assertEquals(1, again.attempts.size)
    }

    @Test fun aLostAnswerFromTheServerSendsNothingTwice() = runTest {
        val r = results("anna"); val a = r.add(8); table.add("anna", a)     // arrived, but the app was closed before it knew
        results("anna").send(); assertEquals(1, table.rows.size)
    }

    @Test fun moreThanAThousandResults() = runTest {
        repeat(2345) { table.add("anna", Attempt("s$it", null, 5, "e$it", 9, 10, true, it.toLong())) }
        val r = results("anna"); r.pull(); assertEquals(2345, r.attempts.size)
        table.pages = 0; r.pull(); assertEquals(1, table.pages)
        table.cap = 500; val b = results("anna"); b.pull(); assertEquals(2345, b.attempts.size)
    }

    @Test fun waitingAnswersAreNeverDropped() = runTest {
        val r = results("anna"); table.down = true
        repeat(2300) { r.add(5, "e$it") }
        assertEquals(2300, results("anna").waiting)
        table.down = false; val b = results("anna"); var rounds = 0; while (b.send()) rounds++
        assertEquals(2300, table.rows.size); assertEquals(22, rounds)
    }

    @Test fun accountsStayApart() = runTest {
        val r = results("anna"); table.down = true; r.add(9)
        r.open("ben"); assertTrue(r.attempts.isEmpty()); table.down = false; r.send(); assertEquals(0, table.rows.size)
        r.open("anna"); assertEquals(1, r.waiting); r.send(); assertEquals("anna", table.rows.single().second)
    }

    @Test fun signingOutDuringASend() = runTest {
        val r = results("anna"); r.add(9); table.hold = CompletableDeferred()
        val job = launch { r.send() }; testScheduler.runCurrent(); r.open(null); r.add(3, "guest"); table.hold!!.complete(Unit); job.join()
        assertEquals(1, r.waiting)                                          // the visitor's own answer was not marked as sent
        assertEquals(0, results("anna").attempts.count { it.ex == "a" && !it.sent })
    }

    @Test fun nothingOfADeletedAccountComesBack() = runTest {
        val r = results("anna"); r.add(9); table.hold = CompletableDeferred()
        val job = launch { r.send() }; testScheduler.runCurrent(); r.open(null); disk.delete("anna"); table.hold!!.complete(Unit); job.join()
        assertNull(disk.read("anna"))
    }

    @Test fun signingOutSendsEverythingFirst() = runTest {
        val r = results("anna"); repeat(250) { r.add(8, "e$it") }
        table.down = true; assertFalse(r.settle()); assertEquals(250, r.waiting)
        table.down = false; assertTrue(r.settle()); assertEquals(250, table.rows.size)
    }

    @Test fun answersFromBeforeSigningInGoAlong() = runTest {
        val r = results(null); r.add(7); assertFalse(r.send()); r.open("anna"); assertEquals(1, r.waiting); r.send()
        assertEquals("anna", table.rows.single().second); assertNull(disk.m[null])
        r.open("ben"); assertTrue(r.attempts.isEmpty())
    }

    @Test fun aFullDeviceKeepsAnswersInMemory() = runTest {
        val r = results("anna"); disk.full = true; r.add(7); assertTrue(r.unsaved); assertEquals(1, r.attempts.size); r.send(); assertEquals(1, table.rows.size)
    }

    @Test fun theBestAttemptCounts() {
        val r = results("anna"); r.add(6); r.add(9); r.add(7); assertEquals(9, r.best(5, "a")?.score); assertNull(r.best(5, "b"))
    }
}

class PlacesTest {
    private val disk = Disk(); private var t = 1_000_000L
    private val table = object : PlaceServer {
        val m = HashMap<String, Place>(); var down = false
        override suspend fun get(user: String): Place? { if (down) throw ServerProblem("down"); return m[user] }
        override suspend fun put(user: String, place: Place) { if (down) throw ServerProblem("down"); if ((m[user]?.at ?: 0) < place.at) m[user] = place.copy(dirty = false) }
    }
    private fun places(u: String?) = Places(table, disk) { t }.also { it.open(u) }

    @Test fun theNewestPlaceWins() = runTest {
        val p = places("anna"); assertTrue(p.note(5, "ue-a")); p.push(); assertEquals("ue-a", table.m["anna"]?.part)
        table.m["anna"] = Place(17, "grs-b", t + 5000); p.pull(); assertEquals(17, p.current?.ch)
        t += 90_000; p.note(5); assertEquals(5, p.current?.ch); assertNull(p.current?.part)
    }

    @Test fun reopeningKeepsTheExerciseAndDoesNotWriteEveryTap() {
        val p = places("anna"); p.note(5, "ue-a"); t += 10_000; assertFalse(p.note(5)); assertFalse(p.note(5, "ue-a")); assertTrue(p.note(5, "ue-b"))
        t += 70_000; assertTrue(p.note(5)); assertEquals("ue-b", p.current?.part)
    }

    @Test fun waitsForTheConnection() = runTest {
        val p = places("anna"); table.down = true; p.note(5, "ue-a"); assertFalse(p.push())
        val q = places("anna"); assertTrue(q.waiting); table.down = false; assertTrue(q.push()); assertEquals(5, table.m["anna"]?.ch); assertFalse(q.waiting)
    }

    @Test fun aVisitorsPlaceMovesAlongOnlyWhenNewer() = runTest {
        places(null).note(9, "ue-x"); table.m["anna"] = Place(5, null, t - 1); val p = places("anna"); p.pull(); assertEquals(9, p.current?.ch); assertTrue(p.waiting)
        places(null).note(3); table.m["ben"] = Place(6, null, t + 9); val q = places("ben"); q.pull(); assertEquals(6, q.current?.ch); assertFalse(q.waiting)
        assertFalse(Place(3, "javascript:x").valid)
    }
}

class MarkupTest {
    private fun List<Span>.s() = joinToString("") { it.text }

    @Test fun words() {
        val f = Markup.fmt("Der {n:Koch} koch{e:t} gern.")
        assertEquals("Der Koch kocht gern.", f.s()); assertEquals('n', f.first { it.text == "Koch" }.mark)
        assertEquals(listOf("kocht", "kocht"), f.filter { it.word == "kocht" }.map { it.word }); assertEquals('e', f.first { it.text == "t" }.mark)
        assertEquals("<b>", Markup.fmt("a <b>").last().let { "<b>" }); assertTrue(Markup.fmt("1 < 2").s() == "1 < 2")
    }

    @Test fun translatedTextIsNotTappableButItsGermanIs() {
        val f = Markup.fmt("\uE000The {n:Hund} barks\uE001"); assertEquals("The Hund barks", f.s()); assertEquals(listOf("Hund"), f.mapNotNull { it.word })
    }

    @Test fun notes() {
        val r = Markup.rich("Mit <b>zu</b> &amp; {d:dem <i>Kind</i>}<br><a href=\"#/g/7\">Kapitel</a> <s>nein</s>")
        assertEquals("Mit zu & dem Kind\nKapitel nein", r.s()); assertTrue(r.first { it.text == "zu" }.bold); assertEquals('d', r.first { it.text == "Kind" }.mark)
        assertEquals("#/g/7", r.first { it.text == "Kapitel" }.href); assertTrue(r.last().strike)
    }

    @Test fun endings() {
        assertEquals(listOf("mach", "st"), Markup.ending("machen", "machst").map { it.text }); assertEquals(listOf('e'), Markup.ending("sein", "bin").map { it.mark })
        assertEquals(listOf("arbeit", "est"), Markup.ending("arbeiten", "arbeit{e:est}").map { it.text })
    }
}
