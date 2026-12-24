package com.deutschklinik.core.account

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun obj(s: String) = Json.parseToJsonElement(s.replace('\'', '"')) as JsonObject

/** Behaves like the `user_data` table: conditional updates, a unique row, an old schema, no connection. */
private class FakeServer : StudyServer {
    var row: StudyRow? = null
    var old = false; var down = false
    var writes = 0; var reads = 0; var open = 0; var mostOpen = 0
    var beforeWrite: (suspend () -> Unit)? = null
    var hold: CompletableDeferred<Unit>? = null
    private fun check() { if (down) throw ServerRefused(0, null, "no connection"); if (old) throw ServerRefused(400, "42703", "old schema") }
    override suspend fun read(user: String): StudyRow? { reads++; check(); return row }
    override suspend fun readOld(user: String): JsonObject = row?.value ?: StudyMerge.EMPTY
    private suspend fun <T> write(block: () -> T): T {
        open++; mostOpen = maxOf(open, mostOpen)
        try { beforeWrite?.let { beforeWrite = null; it() }; hold?.await(); check(); writes++; return block() } finally { open-- }
    }
    override suspend fun update(user: String, revision: Long, value: JsonObject) = write { if (row?.revision != revision) null else { row = StudyRow(revision + 1, value); revision + 1 } }
    override suspend fun insert(user: String, value: JsonObject) = write { if (row != null) throw ServerRefused(409, "23505", "duplicate"); row = StudyRow(0, value); 0L }
}

private class FakeCache(val map: MutableMap<String, StudyRecord> = HashMap()) : StudyCache {
    var full = false
    override fun load(user: String) = map[user]
    override fun save(user: String, record: StudyRecord): Boolean { if (full) return false; map[user] = record; return true }
    override fun remove(user: String) { map.remove(user) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class StudySyncTest {
    private fun device(server: FakeServer, scope: CoroutineScope, cache: FakeCache = FakeCache()) = StudySync(server, cache, scope)
    private fun StudySync.at(vararg path: String): Any? = path.fold(data as Any?) { o, k -> (o as? JsonObject)?.get(k) }?.toString()?.trim('"')

    // --- the website's own scenarios (`tests/account-sync.test.cjs`) ---

    @Test fun devicesKeepEachOthersChangesAcrossSignOut() = runTest {
        val db = FakeServer(); val ca = FakeCache()
        val a = device(db, backgroundScope, ca); val b = device(db, backgroundScope)
        listOf(async { a.start("me") }, async { b.start("me") }).awaitAll()
        a.edit("lists", obj("{'list':{'name':'A','words':['Haus']}}"))
        b.edit(mapOf("decks" to obj("{'deck':{'name':'B'}}"), "prefs" to obj("{'quizzes':{'mine':{'title':'Quiz'}}}")))
        listOf(async { a.push() }, async { b.push() }).awaitAll()
        advanceTimeBy(20_000); a.end()
        val c = device(db, backgroundScope, ca); c.start("me")
        assertEquals("[\"Haus\"]", c.at("lists", "list", "words")); assertEquals("B", c.at("decks", "deck", "name")); assertEquals("Quiz", c.at("prefs", "quizzes", "mine", "title"))
    }

    @Test fun anOldSchemaKeepsWaitingEditsThroughSignOut() = runTest {
        val db = FakeServer().apply { old = true }; val cache = FakeCache()
        val a = device(db, backgroundScope, cache); a.start("me")
        a.edit("prefs", obj("{'quizzes':{'mine':{'title':'recover me'}}}")); a.push(); a.end()
        assertTrue(cache.map.getValue("me").dirty); assertNull(a.at("prefs", "quizzes"))
        db.old = false
        device(db, backgroundScope, cache).start("me")
        assertTrue(db.row!!.value.toString().contains("recover me"))
    }

    @Test fun editsToTheSameFieldAsk() = runTest {
        val db = FakeServer(); val a = device(db, backgroundScope); a.start("me")
        a.edit("lists", obj("{'x':{'name':'initial','words':[]}}")); a.push()
        val cache = FakeCache(); val b = device(db, backgroundScope, cache); b.start("me")
        a.edit("lists", obj("{'x':{'name':'phone','words':[]}}")); a.push()
        b.edit("lists", obj("{'x':{'name':'laptop','words':['Tag']}}")); b.push()
        assertTrue(db.row!!.value.toString().contains("phone")); assertTrue(cache.map.getValue("me").dirty)
        assertEquals(listOf("lists / x / name"), b.conflicts)
        // Nothing is uploaded while the question is open, not even later on its own.
        val before = db.writes; advanceTimeBy(60_000); assertEquals(before, db.writes)
        b.push(MergeChoice.Server)
        assertEquals("phone", b.at("lists", "x", "name")); assertEquals("[\"Tag\"]", b.at("lists", "x", "words"))
        assertFalse(b.dirty); assertTrue(b.conflicts.isEmpty())
    }

    // --- findings of the iPhone app's review ---

    @Test fun keepingThisDevicesEditsReallyKeepsThem() = runTest {
        val db = FakeServer().apply { row = StudyRow(4, obj("{'lists':{'x':{'name':'old'}},'decks':{},'prefs':{}}")) }
        val a = device(db, backgroundScope); a.start("me")
        db.row = StudyRow(5, obj("{'lists':{'x':{'name':'server'}},'decks':{},'prefs':{}}"))
        a.edit("lists", obj("{'x':{'name':'mine'}}")); a.push(); a.push(MergeChoice.Local)
        assertTrue(db.row!!.value.toString().contains("mine")); assertEquals(6L, a.revision)
    }

    @Test fun offlineEditsSurviveAStopAndUploadOnce() = runTest {
        val db = FakeServer().apply { row = StudyRow(0, obj("{'lists':{'a':{'words':['Haus']}},'decks':{},'prefs':{}}")) }; val cache = FakeCache()
        val a = device(db, backgroundScope, cache); a.start("me"); db.down = true
        a.edit("lists", obj("{'a':{'words':['Haus','Baum']}}")); a.push()
        assertTrue(a.failed && a.offline && a.dirty)
        // The app is stopped; another device adds a word; the app starts again.
        db.down = false; db.row = StudyRow(1, obj("{'lists':{'a':{'words':['Haus','Tür']}},'decks':{},'prefs':{}}"))
        val b = device(db, backgroundScope, cache); b.start("me")
        assertEquals("[\"Haus\",\"Tür\",\"Baum\"]", b.at("lists", "a", "words")); assertFalse(b.dirty); assertEquals(1, db.writes)
    }

    @Test fun oneUploadAtATimeAndEditsDuringItFollow() = runTest {
        val db = FakeServer(); val a = device(db, backgroundScope); a.start("me")
        db.hold = CompletableDeferred()
        a.edit("prefs", obj("{'n':1}")); val first = launch { a.push() }; runCurrent()
        a.edit("prefs", obj("{'n':2}")); val second = launch { a.push() }; runCurrent()
        db.hold!!.complete(Unit); first.join(); second.join()
        assertEquals("2", a.at("prefs", "n")); assertTrue(a.dirty)
        advanceTimeBy(1_000); runCurrent()
        assertEquals(1, db.mostOpen); assertFalse(a.dirty); assertTrue(db.row!!.value.toString().contains("\"n\":2"))
    }

    @Test fun aWriteThatMatchesNoRowIsRepeatedNotCountedAsSaved() = runTest {
        val db = FakeServer().apply { row = StudyRow(0, StudyMerge.EMPTY) }; val a = device(db, backgroundScope); a.start("me")
        db.beforeWrite = { db.row = StudyRow(9, obj("{'lists':{},'decks':{'other':{'name':'O'}},'prefs':{}}")) }
        a.edit("decks", obj("{'mine':{'name':'M'}}")); a.push()
        assertEquals("O", a.at("decks", "other", "name")); assertEquals("M", a.at("decks", "mine", "name")); assertFalse(a.dirty); assertEquals(10L, a.revision)
    }

    @Test fun twoFirstWritersBothEndUpInTheRow() = runTest {
        val db = FakeServer(); val a = device(db, backgroundScope); a.start("me")
        db.beforeWrite = { db.row = StudyRow(0, obj("{'lists':{'b':{'words':[]}},'decks':{},'prefs':{}}")) }
        a.edit("lists", obj("{'a':{'words':[]}}")); a.push()
        assertEquals(setOf("a", "b"), (db.row!!.value["lists"] as JsonObject).keys)
    }

    @Test fun accountsNeverMix() = runTest {
        val db = FakeServer(); val cache = FakeCache(); val a = device(db, backgroundScope, cache); a.start("anna")
        db.hold = CompletableDeferred()
        a.edit("prefs", obj("{'secret':true}")); val push = launch { a.push() }; runCurrent()
        val other = FakeServer().also { it.row = StudyRow(0, StudyMerge.EMPTY) }
        a.end(); db.hold!!.complete(Unit); push.join(); advanceUntilIdle()
        assertEquals(StudyMerge.EMPTY, a.data); assertTrue(cache.map.getValue("anna").dirty)
        val b = StudySync(other, cache, backgroundScope); b.start("ben")
        assertNull(b.at("prefs", "secret")); assertNull(cache.map["ben"]?.data?.get("prefs")?.let { (it as JsonObject)["secret"] })
    }

    @Test fun deletedEverywhereStaysDeleted() = runTest {
        val db = FakeServer().apply { row = StudyRow(3, StudyMerge.EMPTY) }
        val cache = FakeCache(hashMapOf("me" to StudyRecord(obj("{'lists':{'x':{'words':[]}},'decks':{},'prefs':{}}"), obj("{'lists':{'x':{'words':[]}},'decks':{},'prefs':{}}"), 2)))
        val a = device(db, backgroundScope, cache); a.start("me")
        assertEquals(StudyMerge.EMPTY, a.data); assertEquals(3L, a.revision)
    }

    @Test fun signOutKeepsOnlyWaitingEdits() = runTest {
        val db = FakeServer(); val cache = FakeCache(); val a = device(db, backgroundScope, cache); a.start("me")
        a.edit("prefs", obj("{'n':1}")); assertTrue(a.settle()); a.end(); assertTrue(cache.map.isEmpty())
        a.start("me"); db.down = true; a.edit("prefs", obj("{'n':2}")); assertFalse(a.settle()); a.end(); assertTrue(cache.map.getValue("me").dirty)
        cache.full = true; a.start("me"); assertFalse(a.keep())
    }

    @Test fun comingBackFetchesOnlyWhenNothingWaits() = runTest {
        val db = FakeServer().apply { row = StudyRow(0, StudyMerge.EMPTY) }; val a = device(db, backgroundScope); a.start("me")
        db.row = StudyRow(1, obj("{'lists':{'n':{'words':[]}},'decks':{},'prefs':{}}")); a.refresh()
        assertEquals(1L, a.revision); assertTrue((a.data["lists"] as JsonObject).containsKey("n"))
    }

    @Test fun mergeRules() {
        val base = obj("{'lists':{'a':{'words':['x','y']}},'decks':{'d':{'cards':{'1':{'due':1,'box':2}}}},'prefs':{'k':1}}")
        val here = obj("{'lists':{'a':{'words':['x','z']}},'decks':{'d':{'cards':{'1':{'due':5,'box':2}}}},'prefs':{'k':1.0}}")
        val there = obj("{'prefs':{'k':1},'decks':{'d':{'cards':{'1':{'box':3,'due':1}}}},'lists':{'a':{'words':['x','y','w']}}}")
        val m = StudyMerge.merge(base, here, there)
        assertEquals(emptyList<String>(), m.conflicts)
        assertTrue(StudyMerge.same(obj("{'lists':{'a':{'words':['x','w','z']}},'decks':{'d':{'cards':{'1':{'due':5,'box':3}}}},'prefs':{'k':1}}"), m.value))
        // Deleted here, changed there: a question, and each answer is honoured.
        val del = StudyMerge.merge(obj("{'lists':{'a':{'name':'1'}}}"), obj("{'lists':{}}"), obj("{'lists':{'a':{'name':'2'}}}"), MergeChoice.Server)
        assertEquals(listOf("lists / a"), del.conflicts); assertEquals("2", (((del.value["lists"] as JsonObject)["a"] as JsonObject)["name"]).toString().trim('"'))
        assertEquals("{\"lists\":{}}", StudyMerge.merge(obj("{'lists':{'a':{'name':'1'}}}"), obj("{'lists':{}}"), obj("{'lists':{'a':{'name':'2'}}}"), MergeChoice.Local).value.toString())
    }

    @Test fun emailsAndSignUpData() {
        assertNull(EmailCheck.problem(" lena@beispiel-schule.de ")); assertEquals(EmailCheck.Problem.Typo("lena@gmail.com"), EmailCheck.problem("lena@gmial.com"))
        for (bad in listOf("", "lena", "lena@", "@x.de", ".lena@x.de", "le..na@x.de", "lena@x", "le na@x.de")) assertEquals(bad, EmailCheck.Problem.Invalid, EmailCheck.problem(bad))
        assertEquals("{\"role\":\"learner\",\"lang\":\"en\",\"name\":\"Lena\",\"level\":\"A2\",\"help_lang\":\"sw\"}", SignUpData.of("learner", "en", " Lena ", "A2", "sw", null, null, null).toString())
        assertEquals("{\"role\":\"teacher\",\"lang\":\"de\",\"info\":{},\"join\":\"ab12\"}", SignUpData.of("teacher", "de", "", "A2", "sw", null, "ab12", "zz").toString())
        val s = TeachingInfo(name = "Schule Blau", orgType = "Sprachschule", website = "blau.example", theme = "#ABCDEF")
        assertEquals("{\"website\":\"https://blau.example\",\"name\":\"Schule Blau\",\"org_type\":\"Sprachschule\",\"theme\":\"#abcdef\"}", s.json(true).toString())
        assertTrue(TeachingInfo(website = "a b").websiteWrong); assertFalse(s.websiteWrong); assertTrue(TeachingInfo().nameMissing)
    }
}
