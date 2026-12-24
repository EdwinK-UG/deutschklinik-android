package com.deutschklinik.core.dictionary

import com.deutschklinik.core.indexJsonArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

class DictionaryTest {
    @Test fun matchesTheWebsite() {
        val root = Json.parseToJsonElement(javaClass.getResource("/dictionary-parity.json")!!.readText()).jsonObject
        for (e in root["entries"]!!.jsonArray.map { it.jsonObject }) {
            val w = e["word"]!!.jsonPrimitive.content; val html = e["html"]!!.jsonPrimitive.content
            assertEquals(w, e["print"]!!.jsonPrimitive.content, DefinitionParser.fingerprint(w, html))
            assertEquals(w, e["gloss"]!!.jsonPrimitive.content, DefinitionParser.gloss(html))
            assertEquals(e["fold"]!!.jsonPrimitive.content, DictText.fold(w))
            assertEquals(e["plain"]!!.jsonPrimitive.content, DictText.plainWord(w))
            assertEquals(w, e["source"]!!.jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.content }, DefinitionParser.english(html))
        }
        for (d in root["days"]!!.jsonArray.map { it.jsonArray.map { n -> n.jsonPrimitive.int } }) assertEquals(d[3], DictText.wordOfDayIndex(997, d[0], d[1], d[2]))
    }

    @Test fun takesADefinitionApart() {
        val html = "<span class=\"core\">★</span> <b>Blaubank</b> <i class=\"g\">die</i>; <span class=\"sn\">1</span> eine <b>blaue</b> Bank <small>|</small> <i class=\"g\">Eins.</i> <a class=\"exsrc\" href=\"https://example.org/\">— Zeitung</a>" +
            "<span class=\"kb\">K</span> Blaubankkissen <span class=\"ib\">i</span> Hinweis • hierzu blaubankig <script>alert(1)</script><a href=\"javascript:x\">kein Link</a> <span class=\"sq\"></span> ID <b>a</b> eins; <b>b</b> zwei"
        val d = DefinitionParser.parse(html, "n")
        assertTrue(d.star); assertNull(d.notice)
        assertEquals("die;", d.grammar.joinToString("") { it.text })
        val s = d.senses.single()
        assertEquals("1", s.number)
        assertEquals(listOf("eine " to RunStyle.Plain, "blaue" to RunStyle.Bold, " Bank" to RunStyle.Plain), s.meaning.map { it.text to it.style })
        assertEquals("Eins.", s.examples.single().plain)
        assertEquals(Run("— Zeitung", RunStyle.Source, "https://example.org/"), s.examples.single().runs.last())
        assertEquals(1, s.compounds.size); assertEquals(1, s.notes.size)
        assertEquals(2, d.idioms.size)
        assertEquals("blaubankig kein Link", d.derived.joinToString("") { it.text })
        assertFalse(d.derived.any { it.style == RunStyle.Link })
    }

    private val core = """{"c":[{"id":"essen","label":"Essen","emoji":"x"}],"n":4,"a":{"Alt":"Bär¹","Bär":"Apfel"},
        "e":[["Apfel","Ap·fel","der","n","essen",3,1,10],["Bär¹","Bär","der","n","",3,1,5],["Bär²","Bär","das","n","",3,0,5],["äpfeln","äp·feln","","v","essen",4,1,9],["-bar","-bar","","adj","essen",4,0,9]]}""".encodeToByteArray()

    @Test fun findsWords() {
        val x = DictIndex.parse(core)
        assertEquals(5, x.entries.size); assertEquals(4, x.mainCount); assertEquals(3, x.counts["essen"])
        assertEquals(listOf("Apfel", "äpfeln"), x.search("ÄPF").map { it.word })
        assertEquals(listOf("Apfel", "äpfeln"), x.search("pf").map { it.word })
        assertEquals("Apfel", x.entry("Bär")!!.word) // an alias wins over a word without its number, as on the site
        assertEquals("Bär¹", x.entry("Alt")!!.word)
        assertEquals("Bär²", x.entry("Bär²")!!.word)
        assertEquals(listOf("Apfel", "äpfeln", "-bar"), x.wordsIn("essen").map { it.word })
        assertTrue(x.search("  -").isEmpty())
    }

    @Test fun aiEntriesNeverReplaceTheBook() {
        val list = AiEntry.parseList("""[{"w":"Apfel","senses":[]},{"w":"Quorf","ar":"der","ps":"Substantiv","en":"<quorf>","q":["Quorfe","Apfel"],"senses":[{"d":"ein Ding","ex":[{"t":"Der Quorf.","src":"Zeitung","url":"","y":2031}]}]},{"w":"Kaputt"},{"w":"Halb","senses":[{"d":"x","ex":[{}]}]}]""")
        assertEquals(listOf("Apfel", "Quorf"), list.map { it.word })
        val x = DictIndex.parse(core).withAi(list).withAi(list).withAlias("Quorfen", "Quorf")
        assertEquals(6, x.entries.size)
        assertFalse(x.entry("Apfel")!!.ai)
        val e = x.entry("Quorfen")!!
        assertTrue(e.ai); assertEquals("n", e.pos); assertEquals(e, x.entry("Quorfe"))
        val d = DefinitionParser.parse(x.aiDefinition(e)!!, e.pos)
        assertEquals("ein Ding", d.senses.single().meaning.single().text)
        assertEquals("Der Quorf.", d.senses.single().examples.single().plain)
        assertEquals("der; engl. <quorf>", d.grammar.joinToString("") { it.text })
        assertNull(x.aiDefinition(x.entry("Apfel")!!))
    }

    @Test fun readsSingleRowsFromTheFile() {
        val json = """ [["a \"]\\",["b"],{"s":[["c",0.9],"d"],"g":"x","z":[1]}], [ "zwei",null,null ],"drei",[]]"""
        val out = ByteArrayOutputStream()
        val at = indexJsonArray(ByteArrayInputStream(json.encodeToByteArray()), out)
        assertEquals(json, out.toString("UTF-8")); assertEquals(5, at.size)
        fun row(i: Int) = json.encodeToByteArray().copyOfRange(at[i], at[i + 1])
        val r = DefRow.parse(row(0))
        assertEquals("a \"]\\", r.html); assertEquals(listOf("c", "d"), r.map[Relation.Synonym]); assertEquals(listOf("b"), r.map[Relation.Family])
        assertEquals("zwei", DefRow.parse(row(1)).html)
        assertEquals(listOf("c" to Relation.Synonym, "b" to Relation.Family, "d" to Relation.Synonym), r.orbit(8) { true })
        try { indexJsonArray(ByteArrayInputStream("""[["a"],["b" """.encodeToByteArray()), ByteArrayOutputStream()); throw AssertionError("accepted half a file") } catch (_: IOException) {}
    }

    /** All real entries against the website's code; runs only where `tools/dictionary-parity.cjs real` has left its files. */
    @Test fun allRealEntriesMatch() {
        val dir = File(System.getenv("DK_REAL_DICT") ?: "/nowhere")
        assumeTrue(File(dir, "real.txt").exists())
        val x = DictIndex.parse(GZIPInputStream(File(dir, "core.bin").inputStream()).readBytes())
        val out = ByteArrayOutputStream()
        val at = indexJsonArray(GZIPInputStream(File(dir, "defs.bin").inputStream()), out)
        val bytes = out.toByteArray(); val want = File(dir, "real.txt").readLines()
        assertEquals(x.coreSize, at.size - 1); assertEquals(want.size, x.coreSize)
        val wrong = ArrayList<String>()
        for (e in x.entries) {
            val html = DefRow.parse(bytes.copyOfRange(at[e.id], at[e.id + 1])).html
            val text = listOf(DefinitionParser.fingerprint(e.word, html), DefinitionParser.gloss(html), DictText.fold(e.word), e.plain) + DefinitionParser.english(html).flatMap { listOf(it.first, it.second) }
            val got = MessageDigest.getInstance("MD5").digest(text.joinToString("\u0001").encodeToByteArray()).joinToString("") { "%02x".format(it) }.take(12)
            if (got != want[e.id]) wrong.add(e.word)
            DefinitionParser.parse(html, e.pos)
        }
        println("real entries: ${want.size}, different: ${wrong.size} ${wrong.take(12)}")
        // One long gloss full of entities is cut a little later, because the app counts "&" as one character.
        assertEquals(emptyList<String>(), wrong - "Mathematische Zeichen (Info)")
    }
}
