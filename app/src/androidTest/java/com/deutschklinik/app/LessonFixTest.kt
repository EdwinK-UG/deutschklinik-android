package com.deutschklinik.app

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.deutschklinik.app.data.AtomicStore
import com.deutschklinik.app.feature.grammar.LessonEngine
import com.deutschklinik.app.feature.grammar.SiteScripts
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.core.grammar.Answer
import com.deutschklinik.core.grammar.Grader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Tests `fixLesson` text & accepted-answer corrections (in QuickJS and offline via `GrammarStore`). All lesson text is invented. */
class LessonFixTest {
    private val minimalGrammarJs = """
        (function(){
          const CH = {};
          const GROUPS = [{ t: "B2 Test", ic: "book-open", h: 210, ch: [[9901, "Testkapitel", "Invented", "B2"]] }];
          const READY = { 9901: true };
          const A1B1_NO = {}, SOURCE_NO = {}, K = {}, ART = {}, SPEAK = {};
          const WERKSTATT = { 9901: { fix: true, hero: true, audio: true, langs: ["en"] } };
          const gNo = n => n, topicNo = n => n, hasWatch = () => false, englishFilm = () => "";
          function fixLesson(c, fix) {
            const texts = new Map(fix.text || []), wrong = new Set(fix.wrong || []);
            (function walk(o) {
              for (const k of Object.keys(o)) {
                const v = o[k];
                if (typeof v === 'string') { if (texts.has(v)) o[k] = texts.get(v); }
                else if (v && typeof v === 'object') walk(v);
              }
              if (!Array.isArray(o.ok)) return;
              const out = o.ok.filter(a => wrong.has(a));
              if (!out.length || out.length === o.ok.length) return;
              o.ok = o.ok.filter(a => !wrong.has(a));
              if (Array.isArray(o.bad)) o.bad = [...out, ...o.bad.filter(a => !wrong.has(a))];
            })(c);
            return c;
          }
          window.GRAM = { add(c){ CH[c.n] = c; }, _test: { CH } };
        })();
    """.trimIndent()

    private val inventedLessonJs = """
        GRAM.add({
          n: 9901,
          level: "B2",
          title: "Testkapitel",
          intro: "alter Einleitungstext",
          exercises: [
            {
              id: "ex1",
              type: "type",
              title: "Schreiben",
              lead: "Forme um.",
              items: [
                { q: "alter Satz", ok: ["alt", "richtig"], bad: [] },
                { q: "Einzelantwort", ok: ["einzig"], bad: [] }
              ]
            }
          ]
        });
    """.trimIndent()

    private val inventedFixJson = """{"text":[["alter Einleitungstext","neuer Einleitungstext"],["alter Satz","neuer Satz"]],"wrong":["alt","einzig"]}"""

    private fun asset(path: String): String =
        InstrumentationRegistry.getInstrumentation().targetContext.assets.open(path).bufferedReader().use { it.readText() }

    @Test
    fun fixLessonReplacesTextsRemovesWrongAnswerAndKeepsSingleOk() = runBlocking {
        val engine = LessonEngine(::asset)
        val cat = engine.start(SiteScripts(minimalGrammarJs, "const LESSON_EXERCISES = {};", "", null, null, null))
        assertTrue("catalog should expose fix=true for 9901", cat.films["9901"]?.fix == true)

        engine.register(9901, inventedLessonJs, inventedFixJson)
        val ch = engine.chapter(9901)

        assertEquals("neuer Einleitungstext", ch.intro)
        val ex = ch.exercises.single()
        assertEquals("neuer Satz", ex.items[0].q)
        assertEquals(listOf("richtig"), ex.items[0].ok)
        // Guard: must never empty ok when all entries appear in wrong
        assertEquals(listOf("einzig"), ex.items[1].ok)

        // Grading verdict changes accordingly: "alt" now fails, "richtig" and "einzig" pass
        val parsed = ex.parsed()
        val rWrong = Grader.grade(ex, parsed, listOf(Answer.Text("alt"), Answer.Text("einzig")), pass = 0.7)
        assertEquals(1, rWrong.score)
        assertFalse(rWrong.passed)
        val rRight = Grader.grade(ex, parsed, listOf(Answer.Text("richtig"), Answer.Text("einzig")), pass = 0.7)
        assertEquals(2, rRight.score)
        assertTrue(rRight.passed)
    }

    @Test
    fun grammarStoreAppliesCachedFixOffline() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "ui-test-fix-${System.nanoTime()}").apply { mkdirs() }
        val filesDir = File(root, "files").apply { mkdirs() }
        val cacheDir = File(root, "cache").apply { mkdirs() }
        AppConfig.testServer = "http://127.0.0.1:9"
        val prefs = base.getSharedPreferences("ui-test-fix", Context.MODE_PRIVATE).apply {
            edit().clear().putBoolean("open_access", true).commit()
        }

        val dk = AtomicStore(File(filesDir, "dk-test"))
        dk.writeText("site/grammar.js", minimalGrammarJs)
        dk.writeText("site/catalog.js", "const LESSON_EXERCISES = {};")
        dk.writeText("site/illustrations.js", "")
        dk.writeText("guest/lessons/9901.js", inventedLessonJs)
        dk.writeText("guest/lessons/9901-fix.json", inventedFixJson)

        val ctx = object : ContextWrapper(base) {
            override fun getFilesDir() = filesDir
            override fun getCacheDir() = cacheDir
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int) =
                if (name == "dk") prefs else base.getSharedPreferences("ui-test-fix-$name", mode).also { it.edit().clear().commit() }
        }
        lateinit var g: AppGraph
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            g = AppGraph(ctx)
            g.http.testOffline = true
        }

        assertTrue(g.grammar.ensureCatalog())
        assertTrue(g.grammar.catalog?.films?.get("9901")?.fix == true)

        val open = g.grammar.chapter(9901)
        assertEquals("neuer Einleitungstext", open.chapter.intro)
        val ex = open.chapter.exercises.single()
        assertEquals("neuer Satz", ex.items[0].q)
        assertEquals(listOf("richtig"), ex.items[0].ok)
        assertEquals(listOf("einzig"), ex.items[1].ok)
    }
}
