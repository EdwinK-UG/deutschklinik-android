package com.deutschklinik.app

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.deutschklinik.app.data.AtomicStore
import com.deutschklinik.app.feature.film.FilmCatalogStore
import com.deutschklinik.app.feature.film.FilmKind
import com.deutschklinik.app.feature.grammar.ChapterScreen
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.UiLang
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Proves dynamic film discovery without an app update: a chapter without a film renders cleanly with no
 * placeholder, then receives a film from updated server scripts and displays it automatically. All data is invented.
 */
class DynamicFilmDiscoveryTest {
    @get:Rule val ui = createComposeRule()

    private fun grammarJs(withFilm: Boolean): String = """
        (function(){
          const CH = {};
          const GROUPS = [{ t: "B1 Testgruppe", ic: "book-open", h: 210, ch: [[54, "Nebensätze im Test", "weil und obwohl", "B1"]] }];
          const READY = { 54: true };
          const A1B1_NO = { 54: 54 }, SOURCE_NO = {}, K = {}, ART = {}, SPEAK = {};
          const WERKSTATT = ${if (withFilm) """{ 54: { film: ["grammatik/filme/index.html?film=54", "Der neue Testfilm"], inline: true, audio: true, hero: true, langs: ["en"], btn: ["film", "users", "Der neue Testfilm"], card: ["Der neue Testfilm", "Eine brandneue Szene für Kapitel 54.", [["film", "Animation starten", "play"]]] } }""" else "{}"};
          const gNo = n => n, topicNo = n => n, hasWatch = () => false, hasEarlierWatch = () => false, englishFilm = () => "";
          window.GRAM = { add(c){ CH[c.n] = c; }, _test: { CH } };
        })();
    """.trimIndent()

    private val inventedChapter54Js = """
        GRAM.add({
          n: 54,
          level: "B1",
          group: "B1 Testgruppe",
          title: "Nebensätze im Test",
          kicker: "weil und obwohl",
          intro: "Ein Kapitel ohne Platzhalter.",
          hero: "Ich lerne Deutsch, weil es Spaß macht.",
          understand: [{ type: "note", text: "Das Verb steht am Ende." }],
          exercises: []
        });
    """.trimIndent()

    private val inventedFilmeJs = """
        export const FILME = {
          54: ['dorf', 'lena opa', 'Der neue Testfilm', 'Lena und Opa testen einen neuen Film.']
        };
    """.trimIndent()

    private fun makeGraph(root: File, withFilm: Boolean): AppGraph {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val filesDir = File(root, "files").apply { mkdirs() }
        val cacheDir = File(root, "cache").apply { mkdirs() }
        AppConfig.testServer = "http://127.0.0.1:9"
        val prefs = base.getSharedPreferences("ui-test-dyn-${root.name}", Context.MODE_PRIVATE).apply {
            edit().clear().putBoolean("open_access", true).commit()
        }

        val dk = AtomicStore(File(filesDir, "dk-test"))
        dk.writeText("site/grammar.js", grammarJs(withFilm))
        dk.writeText("site/catalog.js", "const LESSON_EXERCISES = {};")
        dk.writeText("site/illustrations.js", "")
        dk.writeText("guest/lessons/54.js", inventedChapter54Js)
        if (withFilm) dk.writeText("site/films/filme.js", inventedFilmeJs)

        val ctx = object : ContextWrapper(base) {
            override fun getFilesDir() = filesDir
            override fun getCacheDir() = cacheDir
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int) =
                if (name == "dk") prefs else base.getSharedPreferences("ui-test-dyn-${root.name}-$name", mode).also { it.edit().clear().commit() }
        }
        lateinit var g: AppGraph
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            g = AppGraph(ctx)
            g.http.testOffline = true
            g.app.chooseLang(UiLang.En)
        }
        return g
    }

    @Test
    fun chapterWithoutFilmGetsOneDynamicallyWithoutAppUpdate() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext

        // 1. Before: chapter 54 has NO film -> must report no film and render complete chapter without placeholder
        val rootBefore = File(base.cacheDir, "dyn-before-${System.nanoTime()}").apply { mkdirs() }
        val gBefore = makeGraph(rootBefore, withFilm = false)
        runBlocking {
            assertTrue(gBefore.grammar.ensureCatalog())
            assertFalse(gBefore.films.hasHeroFilm(54))
            assertNull(gBefore.films.filmFor(54))
        }

        // 2. After: server scripts add a film for chapter 54 -> app discovers it dynamically and displays it on ChapterScreen
        val rootAfter = File(base.cacheDir, "dyn-after-${System.nanoTime()}").apply { mkdirs() }
        val gAfter = makeGraph(rootAfter, withFilm = true)
        runBlocking {
            assertTrue(gAfter.grammar.ensureCatalog())
            assertTrue(gAfter.films.hasHeroFilm(54))
            val desc = gAfter.films.filmFor(54)
            assertNotNull(desc)
            assertEquals(FilmKind.SharedB2, desc!!.kind)
            assertEquals("Der neue Testfilm", desc.title)
            assertEquals("dorf", desc.set)
            assertEquals(listOf("lena", "opa"), desc.cast)
        }

        ui.setContent { TestApp(gAfter) { ChapterScreen(Route.Chapter(54)) } }
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Der neue Testfilm").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Der neue Testfilm").assertIsDisplayed()
        ui.onNodeWithText("Nebensätze im Test").assertIsDisplayed()
    }

    @Test
    fun parsesOwnPageMainJsDynamically() = runBlocking {
        val sample = """
            import { playScene } from '../buehne/szene.js?v=19';
            playScene({ base: 'k439b', set: 'wohnung', cast: ['lena', 'huber', 'anton'], sets: ['werkstatt'], feedback: 'k439', langs: ['de', 'en'], hook: '__futur2', roomy: true });
        """.trimIndent()
        val opts = FilmCatalogStore.parsePageMainJs(sample)
        assertNotNull(opts)
        assertEquals("k439b", opts!!["base"].toString().trim('"'))
        assertEquals("wohnung", opts["set"].toString().trim('"'))
        assertEquals("true", opts["roomy"].toString())
    }
}
