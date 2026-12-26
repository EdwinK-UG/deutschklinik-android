package com.deutschklinik.core.grammar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class CourseStatsTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val day = CourseStats.DAY_MS
    private val todayNoon = 1_766_750_400_000L // 2025-12-26T12:00:00Z

    private fun att(ch: Int, ex: String, score: Int, total: Int, at: Long) =
        Attempt("a-$ch-$ex-$at", "u1", ch, ex, score, total, score * 100 >= total * 70, at)

    @Test fun streakCountsBackFromTodayEvenWhenTodayIsMissing() {
        assertEquals(0, CourseStats.streakDays(emptyList(), todayNoon, utc))
        assertEquals(1, CourseStats.streakDays(listOf(att(1, "e1", 1, 1, todayNoon)), todayNoon, utc))
        assertEquals(2, CourseStats.streakDays(listOf(att(1, "e1", 1, 1, todayNoon), att(1, "e2", 1, 1, todayNoon - day)), todayNoon, utc))
        // Today still missing: yesterday + day before still count as a 2-day streak.
        assertEquals(2, CourseStats.streakDays(listOf(att(1, "e1", 1, 1, todayNoon - day), att(1, "e2", 1, 1, todayNoon - 2 * day)), todayNoon, utc))
        // Neither today nor yesterday: streak is broken.
        assertEquals(0, CourseStats.streakDays(listOf(att(1, "e1", 1, 1, todayNoon - 2 * day)), todayNoon, utc))
        // Today + gap yesterday + 2 days ago: only today counts.
        assertEquals(1, CourseStats.streakDays(listOf(att(1, "e1", 1, 1, todayNoon), att(1, "e2", 1, 1, todayNoon - 2 * day)), todayNoon, utc))
    }

    @Test fun readyChaptersOrdersVocabByIdThenGrammarInGroupOrder() {
        val cat = Catalog(
            groups = listOf(
                Group("G", vocab = false, chapters = listOf(
                    ChapterMeta(17, "13", "Akkusativ", "", "A1", ready = true, vocab = false),
                    ChapterMeta(5, "18", "Modalverben", "", "A1", ready = true, vocab = false),
                    ChapterMeta(99, "14", "Draft", "", "B2", ready = false, vocab = false),
                )),
                Group("V", vocab = true, chapters = listOf(
                    ChapterMeta(205, "5", "Essen", "", "A1", ready = true, vocab = true),
                    ChapterMeta(201, "1", "Person", "", "A1", ready = true, vocab = true),
                )),
            ),
        )
        assertEquals(listOf(201, 205, 17, 5), cat.readyChapters().map { it.n })
    }

    @Test fun levelSummaryAndChapterRowMatchWebsitePassMark() {
        val chapters = listOf(
            ChapterMeta(201, "1", "Person", "", "A1", ready = true, vocab = true),
            ChapterMeta(202, "2", "Familie", "", "A1", ready = true, vocab = true),
            ChapterMeta(1, "1", "Pronomen", "", "A1", ready = true, vocab = false),
        )
        val attempts = listOf(
            att(201, "e1", 7, 10, todayNoon - day),
            att(201, "e1", 8, 10, todayNoon),
            att(1, "e1", 6, 10, todayNoon),
        )
        val at70 = CourseStats.levelSummary("A1", chapters, attempts, 70)
        assertEquals(2, at70.vocabCount)
        assertEquals(1, at70.grammarCount)
        assertEquals(2, at70.tried)
        assertEquals(1, at70.passed)
        assertEquals(70, at70.avg)
        assertEquals(67, at70.progressPercent)
        assertEquals(202, at70.nextVocab?.n)
        assertEquals(1, at70.nextGrammar?.n)

        val at85 = CourseStats.levelSummary("A1", chapters, attempts, 85)
        assertEquals(0, at85.passed)

        val best = CourseStats.bestByExercise(attempts)
        val row201 = CourseStats.chapterRow(201, best, 70)
        assertTrue(row201.tried); assertEquals(1, row201.passed); assertEquals(80, row201.avg)
        val row202 = CourseStats.chapterRow(202, best, 70)
        assertFalse(row202.tried); assertEquals(0, row202.passed); assertNull(row202.avg)
    }

    @Test fun assignmentDoneCountAndOverdue() {
        val task = CourseStats.LearnerTask(
            id = "t1", title = "Woche 1", dueAt = "2025-12-25T12:00:00Z", dueAtMs = todayNoon - day, passMark = 80,
            items = listOf(CourseStats.TaskItem(ch = 201), CourseStats.TaskItem(ch = 1, ex = "e1")),
        )
        val best = mapOf((201 to "u1") to 0.85, (201 to "u2") to 0.9, (1 to "e1") to 0.75)
        val done = CourseStats.doneItems(task, best, 70) { ch -> if (ch == 201) listOf("u1", "u2") else listOf("e1") }
        assertEquals(1, done)
        assertTrue(CourseStats.isOverdue(task, ok = false, nowMs = todayNoon))
        assertFalse(CourseStats.isOverdue(task, ok = true, nowMs = todayNoon))
    }

    @Test fun contrastInkChoosesReadableColour() {
        assertEquals(0xFFFFFFFFL, CourseStats.contrastInkArgb("#1f6feb"))
        assertEquals(0xFFFFFFFFL, CourseStats.contrastInkArgb("#0e7490"))
        assertEquals(0xFF14202EL, CourseStats.contrastInkArgb("#facc15"))
        assertEquals(0xFFFFFFFFL, CourseStats.contrastInkArgb(null))
    }
}
