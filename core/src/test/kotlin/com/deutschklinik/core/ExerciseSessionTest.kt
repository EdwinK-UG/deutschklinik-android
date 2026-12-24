package com.deutschklinik.core

import com.deutschklinik.core.grammar.*
import org.junit.Assert.*
import org.junit.Test

class ExerciseSessionTest {
    private val x = Exercise("1", "fill", items = listOf(RawItem(str = "Ich [[esse]] Brot."), RawItem(str = "Du [[isst]] Käse.")))

    @Test fun nothingAnsweredStoresNothing() {
        val s = ExerciseSession.start(x).check(0.7)
        assertEquals(ExerciseSession.Outcome.Nothing, s.outcome)
        assertFalse(s.checked); assertFalse(s.canShow)
    }

    @Test fun solutionOnlyAfterACheckAndThenNothingCounts() {
        var s = ExerciseSession.start(x).answer(0, Answer.Texts(listOf("esse"))).check(0.7)
        assertEquals(ExerciseSession.Outcome.Counted, s.outcome)
        assertEquals(1, s.result!!.score); assertFalse(s.result!!.passed); assertTrue(s.canShow)
        s = s.show()
        assertEquals(Answer.Texts(listOf("isst")), s.answers[1])
        assertEquals("answers are locked", s, s.answer(1, Answer.Texts(listOf("x"))))
        assertEquals(ExerciseSession.Outcome.NotCounted, s.check(0.7).outcome)
    }

    @Test fun changingAnAnswerRemovesItsMark() {
        val s = ExerciseSession.start(x).answer(0, Answer.Texts(listOf("esse"))).check(0.7)
        assertEquals(setOf(0, 1), s.marked)
        assertEquals(setOf(1), s.answer(0, Answer.Texts(listOf("e"))).marked)
    }

    @Test fun typedAnswersStartWithTheGivenText() {
        val t = Exercise("2", "type", items = listOf(RawItem(q = "Mail", ok = listOf("x"), start = "Liebe Anna,", long = true)))
        assertEquals(Answer.Text("Liebe Anna,"), ExerciseSession.start(t).answers.single())
    }

    @Test fun aTappedWordFindsItsBaseForm() {
        assertEquals("geben", Lemmas.candidates("gibt").first())
        assertTrue("Haus" in Lemmas.candidates("Hauses"))
        assertEquals("the chapter's own entry wins", "x", Lemmas.candidates("gibt", mapOf("gibt" to listOf("x"))).first())
    }

    @Test fun pageWordsAreFilledIn() {
        assertEquals("3 von 5 – %4", HelpInfo.fill("%1 von %2 – %4", listOf("3", "5")))
        assertEquals("a \$1", HelpInfo.fill("a %1", listOf("\$1")))
    }
}
