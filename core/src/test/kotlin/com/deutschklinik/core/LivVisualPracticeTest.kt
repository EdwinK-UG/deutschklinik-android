package com.deutschklinik.core

import com.deutschklinik.core.grammar.*
import com.deutschklinik.core.grammar.LivVisualPractice.Phase
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LivVisualPracticeTest {
    private val json = File("../app/src/main/assets/liv-topics.json").readText()
    private val all = LivTopic.read(json)

    @Test fun allTopicsAndEveryFirstRound() {
        assertEquals(30, all.size)
        for (t in all.values) for (reverse in listOf(true, false)) for (bits in 0..15) {
            var p = LivVisualPractice(t,reverse).start()
            val misses = IntArray(2)
            for (i in 0..3) {
                val answer = (bits shr i) and 1
                if (answer != LivTopic.sides[i]) misses[LivTopic.sides[i]]++
                p = p.answer(i,answer)
                assertEquals(p,p.answer(i,1-answer))
            }
            val focus = when { misses.min() == 2 -> 2; misses[0] == 2 -> 0; misses[1] == 2 -> 1; else -> null }
            assertEquals(focus,p.focus)
            if (focus == null) { assertEquals(Phase.Summary,p.phase);continue }
            assertEquals(Phase.Offer,p.phase)
            assertEquals(if (focus == 0) listOf(1,0) else listOf(0,1),p.order)
            p=p.advance().advance()
            assertEquals(setOf(4,5),p.round.toSet())
            for (i in p.round) p=p.answer(i,LivTopic.sides[i])
            assertEquals(Phase.Summary,p.phase)
            assertTrue(p.round.all { p.choices[it] == true })
            assertEquals(focus,p.focus)
        }
    }
    @Test fun realGraderAndReveals() {
        for ((kind,a,b) in listOf(Triple("fill","Hier [[sind]] X.","Dort [[sind]] Y."),
            Triple("choice","Hier ((sind|ist)) X.","Dort ((sind|ist)) Y."))) {
            val s=ExerciseSession.start(Exercise("1",kind,items=listOf(RawItem(str=a),RawItem(str=b))))
            val empty=LivVisualPractice(all.getValue(3))
            val first=s.answer(0,Answer.Texts(listOf("ist"))).check(.7)
            val both=first.answer(1,Answer.Texts(listOf("ist"))).check(.7)
            assertEquals(0,both.result!!.score)
            assertEquals(1,empty.observe(both).focus)
            assertNull(empty.observe(first).observe(first).observe(both).focus)
            assertNull(empty.observe(first.show()).observe(both).focus)
            assertEquals(empty,empty.observe(s.check(.7)))
        }
    }
    @Test fun validityReviewAndDismissal() {
        assertTrue(runCatching { LivTopic.read(json.replace("\"v\": 2","\"v\": 7")) }.isFailure)
        assertTrue(runCatching { LivTopic.read(json.replace("\"cups\"","\"unknown\"")) }.isFailure)
        val now=10*LivReview.DAY
        assertEquals(LivReview.Waiting,LivReview.status(now+2*LivReview.DAY,now))
        assertEquals(LivReview.Due,LivReview.status(now,now))
        assertEquals(LivReview.None,LivReview.status(now-5*LivReview.DAY,now))
        val session=LivVisualPractice(all.getValue(3)).start(review=true)
        assertEquals(setOf(6,7),session.round.toSet())
        assertEquals(Phase.Dismissed,session.dismiss().advance().phase)
        assertTrue(session.dismiss().choices.isEmpty())
    }
}
