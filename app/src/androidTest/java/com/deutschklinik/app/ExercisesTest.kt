package com.deutschklinik.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.feature.grammar.ExerciseCard
import com.deutschklinik.app.feature.grammar.LessonWords
import com.deutschklinik.app.feature.grammar.LocalLessonWords
import com.deutschklinik.app.feature.grammar.OpenChapter
import com.deutschklinik.core.grammar.Chapter
import com.deutschklinik.core.grammar.Exercise
import com.deutschklinik.core.grammar.RawItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** Every exercise type, worked through by touch. All sentences are invented for this test. */
class ExercisesTest {
    @get:Rule val ui = createComposeRule()

    private val fill = Exercise("f", "fill", "Lücken", "Ergänze die <b>richtige</b> Form.", bank = listOf("singt", "singe", "Hut"), bankDone = true, items = listOf(RawItem(str = "(singen) Der Bär [[singt]] im Wald, und ich [[singe]] mit."), RawItem(str = "Das ist mein [[^Hut]].")))
    private val flow = Exercise("w", "fill", "Eine E-Mail", "Ergänze.", flow = true, frame = "mail", subject = "Grüße vom Mond", items = listOf(RawItem(str = "Lieber Fuchs, ich [[bin]] gut"), RawItem(str = "gelandet und [[habe]] schon Käse gefunden.")))
    private val choice = Exercise("c", "choice", "Auswahl", "Wähle.", items = listOf(RawItem(str = "Der Pinguin ((fährt|fahrt|fahren)) heute ((mit dem|mit den)) Roller.")))
    private val cases = Exercise("k", "cases", "Fälle", "Tippe.", items = listOf(RawItem(str = "{n:Der Igel} schenkt {d:der Schnecke} {a:einen Schirm}.")))
    private val type = Exercise("t", "type", "Schreiben", "Forme um.", items = listOf(RawItem(q = "Der Mond scheint. [gestern]", pre = "Gestern", end = ".", ok = listOf("schien der Mond"))))
    private val order = Exercise("o", "order", "Ordnen", "Bilde einen Satz.", items = listOf(RawItem(tiles = listOf("Der Wal", "tanzt", "gern"), ok = listOf("Der Wal tanzt gern"), end = ".")))
    private val match = Exercise("m", "match", "Zuordnen", "Was passt?", items = listOf(RawItem(l = "der Schnee", r = "ist weiß"), RawItem(l = "das Feuer", r = "ist heiß")))
    private val select = Exercise("s", "select", "Ankreuzen", "Was stimmt?", items = listOf(RawItem(q = "Welche Tiere fliegen?", options = listOf("die Eule", "der Elch", "die Mücke"), ok = listOf("die Eule", "die Mücke"))))
    private val all = listOf(fill, flow, choice, cases, type, order, match, select)

    private fun show(dark: Boolean = false, font: Float = 1f, xs: List<Exercise> = all): Pair<AppGraph, OpenChapter> {
        lateinit var g: AppGraph; androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync { g = testGraph() }; val o = OpenChapter(9001, Chapter(9001, exercises = xs))
        ui.setContent { TestApp(g, dark, font) { CompositionLocalProvider(LocalLessonWords provides LessonWords(null, "de")) { Column(Modifier.verticalScroll(rememberScrollState()).testTag("page"), Arrangement.spacedBy(12.dp)) { xs.forEachIndexed { i, x -> ExerciseCard(o, x, "Übung ${i + 1}", Modifier.testTag(x.id)) } } } } }
        return g to o
    }
    private fun inside(id: String, m: androidx.compose.ui.test.SemanticsMatcher) = ui.onNode(m and hasAnyAncestor(hasTestTag(id)), useUnmergedTree = true)
    private fun tap(id: String, text: String) = inside(id, hasText(text)).performScrollTo().performClick()
    private fun write(id: String, field: String, text: String) = inside(id, hasContentDescription(field)).performScrollTo().performTextInput(text)

    @Test fun everyTypeCanBeSolved() {
        val (g, o) = show()
        write("f", "Answer 1, gap 1", "singt"); write("f", "Answer 1, gap 2", "singe"); write("f", "Answer 2, gap 1", "hut"); tap("f", "Prüfen")
        inside("f", hasText("2 von 2 richtig (100 %) – bestanden!")).assertIsDisplayed(); inside("f", hasText("Richtig – aber achte auf Groß- und Kleinschreibung:", substring = true)).assertExists()
        write("w", "Answer 1, gap 1", "bin"); write("w", "Answer 2, gap 1", "hat"); tap("w", "Prüfen"); inside("w", hasText("1 von 2 richtig (50 %) – noch nicht bestanden (ab 70 %)")).assertIsDisplayed()
        tap("c", "fährt"); tap("c", "mit dem"); tap("c", "Prüfen"); inside("c", hasText("bestanden!", substring = true)).assertIsDisplayed()
        tap("k", "Der Igel"); repeat(2) { tap("k", "der Schnecke") }; repeat(3) { tap("k", "einen Schirm") }; tap("k", "Prüfen"); inside("k", hasText("1 von 1 richtig (100 %) – bestanden!")).assertIsDisplayed()
        write("t", "Antwort 1", "schien der Mond"); tap("t", "Prüfen"); inside("t", hasText("bestanden!", substring = true)).assertIsDisplayed()
        for (w in listOf("Der Wal", "tanzt", "gern")) tap("o", w); tap("o", "Prüfen"); inside("o", hasText("bestanden!", substring = true)).assertIsDisplayed()
        for ((l, r) in listOf("der Schnee" to "ist weiß", "das Feuer" to "ist heiß")) { inside("m", hasContentDescription(l)).performScrollTo().performClick(); ui.onNode(hasText(") $r", substring = true) and !hasAnyAncestor(hasTestTag("page"))).performClick() }
        tap("m", "Prüfen"); inside("m", hasText("2 von 2 richtig (100 %) – bestanden!")).assertIsDisplayed()
        tap("s", "die Eule"); tap("s", "die Mücke"); tap("s", "Prüfen"); inside("s", hasText("bestanden!", substring = true)).assertIsDisplayed()
        ui.runOnIdle {
            for (x in all) assertEquals("saved ${x.id}", if (x.id == "w") 50 else 100, g.grammar.results.best(o.n, x.id)?.percent)
        }
        for (x in all) ui.onNodeWithTag(x.id).performScrollTo().save("done-${x.id}")
    }

    @Test fun solutionOnlyAfterTheFirstTryAndNotCounted() {
        val (g, o) = show(xs = listOf(choice))
        inside("c", hasText("Lösung zeigen") ).performScrollTo(); ui.onNode(hasText("Lösung zeigen")).assertIsNotEnabled()
        tap("c", "Prüfen"); ui.runOnIdle { assertNull("nothing answered, nothing saved", g.grammar.results.best(o.n, "c")); assertEquals("Bearbeite zuerst die Aufgaben.", g.app.toast) }
        tap("c", "fahrt"); tap("c", "Prüfen"); inside("c", hasText("0 von 1 richtig (0 %) – noch nicht bestanden (ab 70 %)")).assertIsDisplayed()
        ui.onNode(hasText("Lösung zeigen")).assertIsEnabled().performClick()
        inside("c", hasText("Lösung angezeigt. Mit „Neu“ kannst du es noch einmal versuchen.")).assertIsDisplayed(); inside("c", hasText("Richtig: ", substring = true)).assertExists()
        ui.onNodeWithTag("c").save("solution-c")
        ui.runOnIdle { assertEquals(1, g.grammar.results.attempts.size) }
        tap("c", "Neu"); ui.waitForIdle(); ui.runOnIdle { assertNull(o.session(choice).result) }
    }

    @Test fun picturesOfTheOpenPage() { show(); for (x in all) ui.onNodeWithTag(x.id).performScrollTo().save("open-${x.id}") }
    @Test fun picturesInTheDark() { show(dark = true); for (x in all) ui.onNodeWithTag(x.id).performScrollTo().save("dark-${x.id}") }
    @Test fun picturesInLargeText() { show(font = 2f); for (x in all) ui.onNodeWithTag(x.id).performScrollTo().save("large-${x.id}") }
}
