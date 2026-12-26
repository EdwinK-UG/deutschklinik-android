package com.deutschklinik.app

import com.deutschklinik.app.feature.film.AudioCue
import com.deutschklinik.app.feature.film.BoardEntry
import com.deutschklinik.app.feature.film.PracticeItem
import com.deutschklinik.app.feature.film.SceneMarkup
import com.deutschklinik.app.feature.film.ScenePracticeMath
import com.deutschklinik.app.feature.film.parseSceneCues
import com.deutschklinik.app.feature.film.saidProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for Scene Format v1 parsing, subtitle splitting, timing, and practice grading (invented data only). */
class SceneModelsTest {

    @Test
    fun subtitlePartsRespectsMarksAndAbbreviations() {
        val line = "Hier steht z. B. das {v:Verb} auf Platz zwei, und dann folgt der Rest am Ende des Satzes. Danach kommt noch ein kurzer Satz!"
        val parts = SceneMarkup.subtitleParts(line, max = 72)
        assertTrue("Expected multiple parts, got $parts", parts.size >= 2)
        // Must never split inside {v:Verb}
        assertTrue(parts.any { it.contains("{v:Verb}") })
        // Must not break right after "z."
        assertFalse(parts.any { it.trim().endsWith("z.") })
    }

    @Test
    fun parseSceneCuesReadsActsBoardsAndClearedNullBoards() {
        val dataJson = """
            {
              "title": "Testfilm im Park",
              "start": {"title": "Im Park", "text": "Eine kurze erfundene Szene."},
              "acts": [
                {"name": "Ankunft", "cast": ["opa"], "beats": [[{"place": {"opa": {"x": 0}}}, {"say": "l1"}]]}
              ],
              "boards": {
                "l1": {"title": "Merke ‖ Remember", "turn": 2, "items": [{"chips": [{"t": "eins", "at": "Park"}]}]},
                "l2": null
              },
              "timing": {"l1": [[0.4, 0.2], [0.8, 0.7]]},
              "practice": [
                {"kind": "choice", "part": "p1", "q": "Er ___ schnell.", "options": ["läuft", "laufen", "laufst"], "right": 0, "why": {"1": "Plural!"}}
              ]
            }
        """.trimIndent()
        val cues = mapOf(
            "k999-en-long|data|-" to AudioCue("k999-en-long|data|-", say = dataJson),
            "k999-en-long|l1|elisa" to AudioCue("k999-en-long|l1|elisa", url = "https://example.invalid/l1.mp3", seconds = 3.2, say = "Wir sind im Park."),
            "k999-en-long|l2|elisa" to AudioCue("k999-en-long|l2|elisa", url = null, seconds = 0.0, say = "Weiter geht es."),
            "other-tag|l9|opa" to AudioCue("other-tag|l9|opa", say = "Ignoriert"),
        )
        val parsed = parseSceneCues("k999-en-long", cues)
        assertNotNull(parsed)
        assertEquals("Testfilm im Park", parsed!!.title)
        assertEquals(1, parsed.acts.size)
        assertEquals(2, parsed.lines.size)
        assertTrue(parsed.boards["l1"] is BoardEntry.Content)
        assertEquals(BoardEntry.Cleared, parsed.boards["l2"])
        assertEquals(2, (parsed.boards["l1"] as BoardEntry.Content).turn)

        // Piecewise timing interpolation (`stage.js:said`)
        assertEquals(0.4f, saidProgress(parsed.timing, "l1", 0.2f), 0.001f)
        assertEquals(0.6f, saidProgress(parsed.timing, "l1", 0.45f), 0.001f)
        assertEquals(1.0f, saidProgress(parsed.timing, "l1", 1.0f), 0.001f)
    }

    @Test
    fun practiceMathMatchesWebsiteGrading() {
        // Type: case-sensitive + caps-only detection
        val ok = listOf("Er kauft ein Buch")
        assertTrue(ScenePracticeMath.isTypeRight("Er kauft ein Buch.", ok))
        assertFalse(ScenePracticeMath.isTypeRight("er kauft ein buch", ok))
        assertTrue(ScenePracticeMath.isTypeCapsOnly("er kauft ein buch", ok))
        assertFalse(ScenePracticeMath.isTypeCapsOnly("Er kauft ein Haus", ok))

        // Order diagnosis (`t_end`, `v_2`, `first`, `mid`)
        val orderItem = PracticeItem(
            kind = "order",
            tiles = listOf("Heute", "kann", "er", "singen"),
            roles = listOf("x", "v", "n", "t"),
            ok = listOf("Heute kann er singen"),
            first = 0,
        )
        assertEquals("t_end", ScenePracticeMath.diagnoseOrder(orderItem, listOf(0, 1, 3, 2)).key)
        assertEquals("slip", ScenePracticeMath.diagnoseOrder(orderItem, listOf(0, 1, 3, 2)).anim)
        assertEquals("v_2", ScenePracticeMath.diagnoseOrder(orderItem, listOf(1, 0, 2, 3)).key)
        assertEquals("first", ScenePracticeMath.diagnoseOrder(orderItem, listOf(2, 1, 0, 3)).key)

        // Locate tile seat in target sentence
        assertEquals(1, ScenePracticeMath.locateTile(orderItem.tiles, "Heute kann er singen", 1))
        assertEquals(3, ScenePracticeMath.locateTile(orderItem.tiles, "Heute kann er singen", 3))

        // Dual gap choice & shownSentence
        assertEquals("Er wäre froh, wenn er käme.", ScenePracticeMath.filled("Er ___ froh, wenn er ___.", "wäre … käme"))
        val choiceItem = PracticeItem(kind = "choice", q = "Meldung: „Der Zug ___ pünktlich.“")
        assertEquals("Der Zug fährt pünktlich.", ScenePracticeMath.shownSentence("Meldung: „Der Zug fährt pünktlich.“", ".", choiceItem, "fährt"))
    }
}
