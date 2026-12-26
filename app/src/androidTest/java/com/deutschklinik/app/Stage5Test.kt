package com.deutschklinik.app

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.deutschklinik.app.data.AtomicStore
import com.deutschklinik.app.feature.account.AuthSession
import com.deutschklinik.app.feature.account.AuthUser
import com.deutschklinik.app.feature.account.KeystoreVault
import com.deutschklinik.app.feature.account.accountDir
import com.deutschklinik.app.feature.home.CourseScreen
import com.deutschklinik.app.feature.home.LearnerHomeScreen
import com.deutschklinik.app.feature.study.ListPage
import com.deutschklinik.app.feature.study.StudyPage
import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.net.json
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.state.UiLang
import com.deutschklinik.core.account.Cards
import com.deutschklinik.core.grammar.Catalog
import com.deutschklinik.core.grammar.ChapterMeta
import com.deutschklinik.core.grammar.ExerciseMeta
import com.deutschklinik.core.grammar.Group
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Stage 5 UI tests: word lists, flashcards (dictionary + C1 Wortwelt), learner home and course page. All data is invented. */
class Stage5Test {
    @get:Rule val ui = createComposeRule()

    private fun seedGraph(
        user: AuthUser? = null,
        profile: JsonObject? = null,
        org: JsonObject? = null,
        withDict: Boolean = false,
        catalog: Catalog? = null,
    ): AppGraph {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "ui-test-s5-${System.nanoTime()}").apply { mkdirs() }
        val filesDir = File(root, "files").apply { mkdirs() }
        val cacheDir = File(root, "cache").apply { mkdirs() }
        AppConfig.testServer = "http://127.0.0.1:9"
        val prefs = base.getSharedPreferences("ui-test-s5", Context.MODE_PRIVATE).apply { edit().clear().commit() }

        val dk = AtomicStore(File(filesDir, "dk-test"))
        if (user != null) {
            val session = AuthSession("tok", "ref", System.currentTimeMillis() / 1000 + 3600, user)
            KeystoreVault(dk).write("session", AppJson.encodeToString(AuthSession.serializer(), session))
            if (profile != null) dk.writeText("${accountDir(user.id)}/profile.json", profile.toString())
            if (org != null) dk.writeText("${accountDir(user.id)}/org.json", org.toString())
        }
        if (catalog != null) {
            dk.writeText("site/catalog.json", AppJson.encodeToString(Catalog.serializer(), catalog))
        }
        if (withDict) {
            val dictDir = File(filesDir, "dictionary").apply { mkdirs() }
            File(dictDir, "core-1.json").writeText(
                """{"e":[["Schneefuchs","Schnee·fuchs","der","n","tiere",0,1,0],["Mondkäse","Mond·käse","der","n","essen",0,1,0]],"c":[{"id":"tiere","label":"Tiere","emoji":"🦊"}],"n":2,"a":{}}"""
            )
            prefs.edit().putString("dict_pair", "1|1").commit()
        }

        val ctx = object : ContextWrapper(base) {
            override fun getFilesDir() = filesDir
            override fun getCacheDir() = cacheDir
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int) =
                if (name == "dk") prefs else base.getSharedPreferences("ui-test-s5-$name", mode).also { it.edit().clear().commit() }
        }
        lateinit var g: AppGraph
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            g = AppGraph(ctx)
            g.app.chooseLang(UiLang.En)
        }
        return g
    }

    private fun inventedCatalog() = Catalog(
        groups = listOf(
            Group("A1 Wortschatz", vocab = true, lv = "A1", chapters = listOf(
                ChapterMeta(201, "1", "Im Garten", "Blumen und Bäume", "A1", ready = true, vocab = true, groupTitle = "A1 Wortschatz"),
            )),
            Group("A1 Grammatik", lv = "A1", chapters = listOf(
                ChapterMeta(1, "1", "Artikel und Nomen", "der, die, das", "A1", ready = true, vocab = false, groupTitle = "A1 Grammatik"),
            )),
            Group("A2 Wortschatz", vocab = true, lv = "A2", chapters = listOf(
                ChapterMeta(217, "1", "Im Zug", "Reisen mit der Bahn", "A2", ready = true, vocab = true, groupTitle = "A2 Wortschatz"),
            )),
            Group("A2 Grammatik", lv = "A2", chapters = listOf(
                ChapterMeta(13, "13", "Perfekt im Alltag", "haben und sein", "A2", ready = true, vocab = false, groupTitle = "A2 Grammatik"),
            )),
            Group("B1 Grammatik", lv = "B1", chapters = listOf(
                ChapterMeta(40, "40", "Nebensätze", "weil und obwohl", "B1", ready = true, vocab = false, groupTitle = "B1 Grammatik"),
            )),
        ),
        exercisesByChapter = mapOf(
            "201" to listOf(ExerciseMeta("ex1", "Übung 1")),
            "1" to listOf(ExerciseMeta("ex1", "Übung 1")),
            "217" to listOf(ExerciseMeta("ex1", "Übung 1")),
            "13" to listOf(ExerciseMeta("ex1", "Übung 1")),
            "40" to listOf(ExerciseMeta("ex1", "Übung 1")),
        ),
    )

    @Test
    fun wordListRemoveCreateCardsAndStudyNormalCard() {
        val user = AuthUser("u0", "kira@example.invalid")
        val profileJson = JsonObject(mapOf(
            "user_id" to JsonPrimitive("u0"),
            "display_name" to JsonPrimitive("Kira Wald"),
            "role" to JsonPrimitive("learner"),
            "level" to JsonPrimitive("A1"),
            "unlocked" to JsonArray(listOf(JsonPrimitive("A1"))),
        ))
        val g = seedGraph(user = user, profile = profileJson, withDict = true)
        lateinit var listId: String
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            listId = g.study.createList("Winterwörter", listOf("Schneefuchs", "Mondkäse"))
        }

        var studyDeckId by mutableStateOf<String?>(null)
        ui.setContent {
            TestApp(g) {
                val deck = studyDeckId
                if (deck == null) ListPage(listId) else StudyPage(deck)
            }
        }
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Schneefuchs").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Mondkäse").assertIsDisplayed()

        // Remove one word from the list
        ui.onNodeWithContentDescription("Remove from the list: Mondkäse").performClick()
        ui.waitForIdle()
        ui.onNodeWithText("1 word").assertIsDisplayed()

        // Create flashcards from the remaining word
        ui.onNodeWithText("Create cards").performClick()
        ui.waitForIdle()
        ui.runOnIdle {
            assertEquals(1, g.study.decks.size)
            val deckId = g.study.decks.keys.first()
            assertTrue(Cards.cards(g.study.decks.getValue(deckId)).containsKey("Schneefuchs"))
            studyDeckId = deckId
        }

        // Now study the created normal dictionary card
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Show the answer").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Schneefuchs").assertIsDisplayed()
        ui.onNodeWithText("Show the answer").performClick()
        ui.waitForIdle()
        ui.onNodeWithText("Easy").assertIsDisplayed().performClick()
        ui.waitForIdle()
        ui.onNodeWithText("All done").assertIsDisplayed()
    }

    @Test
    fun c1WorldCardCanBeRevealedAndGraded() {
        val g = seedGraph()
        val payload = JsonObject(mapOf(
            "id" to JsonPrimitive("sternenbruecke"),
            "term" to JsonPrimitive("Sternenbrücke"),
            "article" to JsonPrimitive("die"),
            "display" to JsonPrimitive("die Sternenbrücke"),
            "en" to JsonArray(listOf(JsonPrimitive("star bridge"), JsonPrimitive("skyway"))),
            "forms" to JsonArray(listOf(JsonPrimitive("die Sternenbrücken"))),
            "note" to JsonPrimitive("Poetisches Bild für einen klaren Nachthimmel."),
        ))
        lateinit var deckId: String
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            g.study.put("C1 Testwelt", mapOf("sternenbruecke" to mapOf("vocabulary" to payload)))
            deckId = g.study.decks.keys.first()
        }

        ui.setContent { TestApp(g) { StudyPage(deckId) } }
        ui.onNodeWithText("Erst erinnern. Dann umdrehen.").assertIsDisplayed()
        ui.onNodeWithText("star bridge · skyway").assertIsDisplayed()
        ui.onNodeWithText("Show the answer").performClick()
        ui.waitForIdle()
        ui.onNodeWithText("C1 · DEINE WORTKARTE", ignoreCase = true).assertIsDisplayed()
        ui.onNodeWithText("die Sternenbrücke").assertIsDisplayed()
        ui.onNodeWithText("Easy").performClick()
        ui.waitForIdle()
        ui.onNodeWithText("All done").assertIsDisplayed()
    }

    @Test
    fun learnerHomeAndCourseNavigation() {
        val user = AuthUser("u1", "mila@example.invalid")
        val profileJson = JsonObject(mapOf(
            "user_id" to JsonPrimitive("u1"),
            "display_name" to JsonPrimitive("Mila Nord"),
            "role" to JsonPrimitive("learner"),
            "level" to JsonPrimitive("A2"),
            "unlocked" to JsonArray(listOf(JsonPrimitive("A1"), JsonPrimitive("A2"))),
        ))
        val g = seedGraph(user = user, profile = profileJson, catalog = inventedCatalog())
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            g.grammar.record(217, "ex1", 5, 5, true, emptyList())
        }
        val profile = g.account.profile!!

        var courseLevel by mutableStateOf<String?>(null)
        ui.setContent {
            TestApp(g) {
                val lv = courseLevel
                if (lv == null) LearnerHomeScreen(profile) else CourseScreen(lv)
            }
        }
        ui.waitUntil(5_000) { ui.onAllNodesWithText("My courses").fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasText("Hello Mila!", substring = true)).assertIsDisplayed()
        ui.onNodeWithText("day streak").assertIsDisplayed()
        assertEquals(3, ui.onAllNodesWithText("1").fetchSemanticsNodes().size)

        // Tap "Open course" -> navigates to Route.Course
        ui.onAllNodesWithText("Open course").onFirst().performScrollTo().performClick()
        ui.waitForIdle()
        ui.runOnIdle {
            val top = g.app.stack(Tab.Start).last()
            assertTrue("expected Route.Course, got $top", top is Route.Course)
            courseLevel = "A2"
        }

        // Render CourseScreen for A2, verify chapters, then tap locked B1 tab
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Im Zug").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Perfekt im Alltag").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("B1").performScrollTo().performClick()
        ui.waitForIdle()
        ui.onNodeWithText("You are not enrolled in this level").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun schoolLearnerHomeDarkAndLargeText() {
        val user = AuthUser("u2", "ben@example.invalid")
        val profileJson = JsonObject(mapOf(
            "user_id" to JsonPrimitive("u2"),
            "display_name" to JsonPrimitive("Ben Polar"),
            "role" to JsonPrimitive("learner"),
            "level" to JsonPrimitive("A1"),
            "org_id" to JsonPrimitive("org-polar"),
            "unlocked" to JsonArray(listOf(JsonPrimitive("A1"))),
        ))
        val orgJson = JsonObject(mapOf(
            "id" to JsonPrimitive("org-polar"),
            "name" to JsonPrimitive("Schule Polarstern"),
            "kind" to JsonPrimitive("school"),
            "theme" to JsonPrimitive("#2563eb"),
            "cover" to JsonPrimitive("waves"),
            "welcome" to JsonPrimitive("Willkommen im Winterkurs."),
            "class" to JsonObject(mapOf(
                "name" to JsonPrimitive("A1 Abendkurs"),
                "level" to JsonPrimitive("A1"),
                "term_name" to JsonPrimitive("Winter 2026"),
                "starts_on" to JsonPrimitive("2026-10-01"),
                "ends_on" to JsonPrimitive("2026-12-20"),
                "schedule" to JsonPrimitive("Mo & Mi 18:00"),
                "pass_mark" to JsonPrimitive(75),
            )),
        ))
        val g = seedGraph(user = user, profile = profileJson, org = orgJson, catalog = inventedCatalog())
        val profile = g.account.profile!!

        ui.setContent { TestApp(g, dark = true, font = 2f) { LearnerHomeScreen(profile) } }
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Schule Polarstern").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Schule Polarstern").assertIsDisplayed()
        ui.onNodeWithText("Winter 2026", ignoreCase = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("A1 Abendkurs").performScrollTo().assertIsDisplayed()
    }
}
