package com.deutschklinik.app

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.deutschklinik.app.feature.film.AudioCue
import com.deutschklinik.app.feature.film.FilmDescriptor
import com.deutschklinik.app.feature.film.FilmKind
import com.deutschklinik.app.feature.film.FilmPlayerFrame
import com.deutschklinik.app.feature.film.SceneController
import com.deutschklinik.app.feature.film.StageMode
import com.deutschklinik.app.feature.film.parseSceneCues
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.app.state.UiLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Instrumented device tests for the unified Scene Format v1 player using invented scene data only:
 * 1. Unknown steps are skipped & logged without crashing while later steps execute.
 * 2. Act jumping, pause/resume, CC subtitles toggle (persisted), and mute toggle work.
 * 3. Failed character loading shows the `#nofig` "Try again" overlay and recovers on retry.
 * 4. Post-film practice (`choice` 2-miss reveal, `type` case-sensitive + caps hint, `order`) grades identically to `practice.js`.
 */
class ScenePlayerTest {
    @get:Rule val ui = createComposeRule()

    private fun makeGraph(tag: String): AppGraph {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "scene-test-$tag-${System.nanoTime()}").apply { mkdirs() }
        val filesDir = File(root, "files").apply { mkdirs() }
        val cacheDir = File(root, "cache").apply { mkdirs() }
        AppConfig.testServer = "http://127.0.0.1:9"
        val prefs = base.getSharedPreferences("ui-test-scene-$tag", Context.MODE_PRIVATE).apply {
            edit().clear().putBoolean("open_access", true).putString("buehne_cc", "on").commit()
        }
        val ctx = object : ContextWrapper(base) {
            override fun getFilesDir() = filesDir
            override fun getCacheDir() = cacheDir
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int) =
                if (name == "dk") prefs else base.getSharedPreferences("ui-test-scene-$tag-$name", mode).also { it.edit().clear().commit() }
        }
        lateinit var g: AppGraph
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            g = AppGraph(ctx)
            g.http.testOffline = true
            g.app.chooseLang(UiLang.En)
        }
        return g
    }

    private fun inventedScene(): com.deutschklinik.app.feature.film.SceneData {
        val dataJson = """
            {
              "title": "Erfinder-Testfilm",
              "start": {"title": "Erfinder-Testfilm", "text": "Synthetische Testszene"},
              "acts": [
                {
                  "name": "Erster Teil",
                  "cast": [],
                  "beats": [
                    [{"teleport_ufo": {"x": 99}}, {"say": "l1"}],
                    [{"say": "l2"}]
                  ]
                },
                {
                  "name": "Zweiter Teil",
                  "cast": [],
                  "beats": [
                    [{"say": "l3"}]
                  ]
                }
              ],
              "boards": {
                "l1": {"title": "Testtafel", "items": [{"chips": [{"t": "Hallo", "at": "Welt"}]}]}
              },
              "why": {
                "form": "Falsche Form.",
                "caps": "Achte auf Großschreibung!",
                "type": "Versuch es noch einmal.",
                "t_end": "Das Ende gehört nach hinten."
              },
              "practiceStage": {"cast": [], "start": [], "end": [], "afterMiss": 0.2},
              "practice": [
                {
                  "kind": "choice",
                  "part": "p1",
                  "q": "Der Ball ___ blau.",
                  "options": ["ist", "bist", "seid"],
                  "right": 0,
                  "why": {"1": "Nicht mit du.", "2": "Nicht mit ihr."}
                },
                {
                  "kind": "type",
                  "part": "p1",
                  "cue": "Schreib den Satz:",
                  "ok": ["Blau ist gut"],
                  "end": "."
                },
                {
                  "kind": "order",
                  "part": "p1",
                  "cue": "Ordne die Wörter:",
                  "tiles": ["Wir", "gehen", "heim"],
                  "roles": ["n", "v", "t"],
                  "ok": ["Wir gehen heim"],
                  "end": "."
                }
              ]
            }
        """.trimIndent()
        val cues = mapOf(
            "k998-en-long|data|-" to AudioCue("k998-en-long|data|-", say = dataJson),
            "k998-en-long|l1|elisa" to AudioCue("k998-en-long|l1|elisa", say = "Hallo Welt im Test!"),
            "k998-en-long|l2|elisa" to AudioCue("k998-en-long|l2|elisa", say = "Weiter im ersten Teil."),
            "k998-en-long|l3|elisa" to AudioCue("k998-en-long|l3|elisa", say = "Jetzt im zweiten Teil."),
        )
        return parseSceneCues("k998-en-long", cues)!!
    }

    @Test
    fun unknownStepSkippedAndControlsActJumpSubtitlesWork() {
        val g = makeGraph("ctrl")
        val desc = FilmDescriptor(chapter = 998, kind = FilmKind.OwnPage, base = "k998", set = "dorf", cast = emptyList(), title = "Erfinder-Testfilm", langs = listOf("en"))
        lateinit var controller: SceneController
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            controller = SceneController(g, desc, "en", testSceneData = inventedScene())
        }
        ui.setContent { TestApp(g) { FilmPlayerFrame(controller, isStandalone = false) } }

        // Wait until start button is enabled
        ui.waitUntil(5_000) { controller.startReady }
        ui.onNodeWithText("▶ Watch").performClick()

        // Unknown step `teleport_ufo` must be skipped without crash, and `l1` + board `Testtafel` appear!
        ui.waitUntil(5_000) { controller.caption?.lineId == "l1" && controller.board?.board?.title == "Testtafel" }
        // Pause immediately so unvoiced reading timer never races Act 2's clearAll() on a slow emulator
        ui.onNodeWithContentDescription("Pause").performClick()
        assertTrue(controller.paused)
        ui.onNodeWithText("Testtafel").assertIsDisplayed()
        ui.onNodeWithContentDescription("Resume").performClick()
        assertFalse(controller.paused)

        // CC toggle hides subtitles and persists in SharedPreferences
        ui.onNodeWithContentDescription("Hide subtitles").performClick()
        assertFalse(controller.ccEnabled)
        assertEquals("off", g.prefs.getString("buehne_cc", "on"))
        ui.onNodeWithContentDescription("Show subtitles").performClick()
        assertTrue(controller.ccEnabled)

        // Mute toggle
        ui.onNodeWithContentDescription("Sound on").performClick()
        assertTrue(controller.muted)

        // Act jumping: jump directly to Act 2 ("2") -> plays `l3`
        ui.onNodeWithText("2").performClick()
        ui.waitUntil(5_000) { controller.currentAct == 1 && controller.caption?.lineId == "l3" }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { controller.dispose() }
    }

    @Test
    fun failedCharacterShowsRetryOverlayAndRecovers() {
        val g = makeGraph("retry")
        val shouldFail = AtomicBoolean(true)
        val desc = FilmDescriptor(chapter = 997, kind = FilmKind.OwnPage, base = "k997", set = "dorf", cast = listOf("opa"), title = "Retry Test", langs = listOf("en"))
        val scene = inventedScene()
        lateinit var controller: SceneController
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            controller = SceneController(
                g = g,
                desc = desc,
                initialLang = "en",
                testSceneData = scene,
                testCastFetcher = {
                    if (shouldFail.get()) throw RuntimeException("simulated network drop")
                    ByteArray(16) // synthetic non-empty payload for loader completion
                },
            )
        }
        ui.setContent { TestApp(g) { FilmPlayerFrame(controller, isStandalone = false) } }

        // After retry backoff (1s + 2.5s + 5s = 8.5s), `#nofig` must show "Try again"
        ui.waitUntil(14_000) { controller.castLoader.noFigVisible && controller.castLoader.noFigCanRetry }
        ui.onNodeWithText("Try again").assertIsDisplayed()

        // Allow fetch to succeed, tap "Try again", overlay clears and start becomes ready
        shouldFail.set(false)
        ui.onNodeWithText("Try again").performClick()
        ui.waitUntil(5_000) { !controller.castLoader.noFigVisible && controller.startReady }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { controller.dispose() }
    }

    @Test
    fun postFilmPracticeChoiceTypeOrderMatchesWebsite() {
        val g = makeGraph("prac")
        val desc = FilmDescriptor(chapter = 996, kind = FilmKind.OwnPage, base = "k996", set = "dorf", cast = emptyList(), title = "Practice Test", langs = listOf("en"))
        lateinit var controller: SceneController
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            controller = SceneController(g, desc, "en", testSceneData = inventedScene())
        }
        ui.setContent { TestApp(g) { FilmPlayerFrame(controller, isStandalone = false) } }

        ui.waitUntil(5_000) { controller.startReady }
        ui.onNodeWithText("Play along").performClick()

        // Item 1 (choice of 3): 2 wrong picks must reveal answer (`practice.js`)
        ui.waitUntil(5_000) { controller.mode == StageMode.Practice && controller.practiceUi.item?.kind == "choice" && !controller.practiceUi.busy }
        ui.onNodeWithText("bist").performClick()
        ui.waitUntil(3_000) { controller.practiceUi.verdictText.contains("Nicht mit du.") && !controller.practiceUi.busy }
        ui.onNodeWithText("seid").performClick()
        ui.waitUntil(3_000) { controller.practiceUi.verdictText.contains("The right answer:") }

        // Item 2 (type): lowercase triggers `caps` hint, exact case passes
        ui.waitUntil(5_000) { controller.practiceUi.item?.kind == "type" && !controller.practiceUi.busy }
        ui.onNodeWithText("Write …").performTextInput("blau ist gut")
        ui.onNodeWithText("OK").performClick()
        ui.waitUntil(3_000) { controller.practiceUi.verdictText.contains("Großschreibung") && !controller.practiceUi.busy }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { controller.updateTyped("Blau ist gut") }
        ui.onNodeWithText("OK").performClick()

        // Item 3 (order): tap tiles in order Wir, gehen, heim -> Check -> Done!
        ui.waitUntil(5_000) { controller.practiceUi.item?.kind == "order" && !controller.practiceUi.busy }
        ui.onNodeWithText("Wir").performClick()
        ui.onNodeWithText("gehen").performClick()
        ui.onNodeWithText("heim").performClick()
        ui.onNodeWithText("Check").performClick()

        ui.waitUntil(5_000) { controller.practiceUi.finished }
        // First try right count: 0 (choice missed) + 0 (type took 2 tries) + 1 (order 1st try) = 1 of 3
        assertEquals(1, controller.practiceUi.score)
        assertEquals(3, controller.practiceUi.asked)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { controller.dispose() }
    }
}
