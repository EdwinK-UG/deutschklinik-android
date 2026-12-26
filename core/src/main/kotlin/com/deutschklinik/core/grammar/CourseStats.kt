package com.deutschklinik.core.grammar

import com.deutschklinik.core.JsText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

/** All ready chapters in the website's course order (`GRAM.chapters()`): vocabulary topics by id, then grammar in learning order. */
fun Catalog.readyChapters(): List<ChapterMeta> =
    groups.flatMap { it.chapters }
        .filter { it.ready }
        .sortedWith(compareBy<ChapterMeta> { !it.vocab }.thenBy { if (it.vocab) it.n else 0 })

/** Pure maths for the learner's home (`viewLearner`) and course page (`viewCourse`, `konto.js:500-625`). API 24 safe (no `java.time`). */
object CourseStats {
    const val DAY_MS: Long = 86_400_000L
    private val SAFE_EX = Regex("^[A-Za-z0-9_-]{1,40}$")

    fun validChapter(n: Int?): Int? = n?.takeIf { it in 0..99_999 }
    fun validExercise(ex: String?): String? = ex?.takeIf { SAFE_EX.matches(it) }

    /** Best score ratio per `(chapter, exercise)` (`bestMap`, `konto.js:514`). */
    fun bestByExercise(attempts: List<Attempt>): Map<Pair<Int, String>, Double> {
        val out = HashMap<Pair<Int, String>, Double>()
        for (a in attempts) {
            if (a.total <= 0) continue
            val k = a.ch to a.ex
            val s = a.score.toDouble() / a.total
            val prev = out[k]
            if (prev == null || s > prev) out[k] = s
        }
        return out
    }

    /** Days in a row with at least one attempt, counting back from today; today may still be missing (`konto.js:571`). */
    fun streakDays(attempts: List<Attempt>, nowMs: Long, tz: TimeZone = TimeZone.getDefault()): Int {
        if (attempts.isEmpty()) return 0
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = tz }
        val days = attempts.mapTo(HashSet()) { fmt.format(Date(it.at)) }
        var streak = 0
        for (i in 0 until 400) {
            if (fmt.format(Date(nowMs - i * DAY_MS)) in days) streak++
            else if (i > 0) break
        }
        return streak
    }

    data class Kpis(val streak: Int, val week: Int, val lastAt: Long?, val lastChapter: Int?, val passed: Int)

    fun kpis(attempts: List<Attempt>, passMarkPercent: Int, nowMs: Long, tz: TimeZone = TimeZone.getDefault()): Kpis {
        val week = attempts.count { nowMs - it.at < 7 * DAY_MS }
        val last = attempts.maxByOrNull { it.at }
        val passed = bestByExercise(attempts).values.count { it * 100.0 >= passMarkPercent }
        return Kpis(streakDays(attempts, nowMs, tz), week, last?.at, last?.ch, passed)
    }

    /** Whole days elapsed since [atMs] (`ago()` in `konto.js:61`). */
    fun daysAgo(atMs: Long, nowMs: Long): Long = floor((nowMs - atMs).toDouble() / DAY_MS).toLong()

    data class LevelSummary(
        val chapters: List<ChapterMeta>,
        val vocabCount: Int,
        val grammarCount: Int,
        val tried: Int,
        val passed: Int,
        val avg: Int?,
        val progressPercent: Int,
        val nextVocab: ChapterMeta?,
        val nextGrammar: ChapterMeta?,
    ) {
        val total: Int get() = chapters.size
    }

    /** Progress summary for one CEFR level (`levelStats`, `konto.js:557-564`). */
    fun levelSummary(level: String, readyChapters: List<ChapterMeta>, attempts: List<Attempt>, passMarkPercent: Int): LevelSummary {
        val cs = readyChapters.filter { it.level == level }
        val ids = cs.mapTo(HashSet()) { it.n }
        val mine = attempts.filter { it.ch in ids }
        val b = bestByExercise(mine)
        val pm = passMarkPercent / 100.0
        val triedSet = mine.mapTo(HashSet()) { it.ch }
        val vals = b.values
        val avg = if (vals.isEmpty()) null else (vals.average() * 100.0).roundToInt()
        val nextV = cs.firstOrNull { it.vocab && it.n !in triedSet } ?: cs.firstOrNull { it.vocab }
        val nextG = cs.firstOrNull { !it.vocab && it.n !in triedSet } ?: cs.firstOrNull { !it.vocab }
        return LevelSummary(
            chapters = cs,
            vocabCount = cs.count { it.vocab },
            grammarCount = cs.count { !it.vocab },
            tried = triedSet.size,
            passed = vals.count { it >= pm },
            avg = avg,
            progressPercent = JsText.percent(triedSet.size, cs.size),
            nextVocab = nextV,
            nextGrammar = nextG,
        )
    }

    data class ChapterRowSummary(val tried: Boolean, val passed: Int, val avg: Int?)

    /** Per-chapter summary on the course page (`viewCourse`, `konto.js:611`). */
    fun chapterRow(chapterN: Int, best: Map<Pair<Int, String>, Double>, passMarkPercent: Int): ChapterRowSummary {
        val vals = best.entries.filter { it.key.first == chapterN }.map { it.value }
        val pm = passMarkPercent / 100.0
        return ChapterRowSummary(
            tried = vals.isNotEmpty(),
            passed = vals.count { it >= pm },
            avg = if (vals.isEmpty()) null else (vals.average() * 100.0).roundToInt(),
        )
    }

    data class TaskItem(val ch: Int, val ex: String? = null, val required: List<String>? = null)

    data class LearnerTask(
        val id: String,
        val title: String,
        val dueAt: String? = null,
        val dueAtMs: Long? = null,
        val passMark: Int? = null,
        val items: List<TaskItem> = emptyList(),
    )

    /** How many items of an assignment the learner has passed (`doneTask`, `konto.js:517-523`). */
    fun doneItems(
        task: LearnerTask,
        best: Map<Pair<Int, String>, Double>,
        defaultPassMark: Int,
        requiredForChapter: (Int) -> List<String>,
    ): Int {
        val need = task.passMark ?: defaultPassMark
        return task.items.count { item ->
            val ids = if (item.ex != null) listOf(item.ex) else (item.required ?: requiredForChapter(item.ch))
            ids.isNotEmpty() && ids.all { id -> (best[item.ch to id] ?: -1.0) * 100.0 >= need }
        }
    }

    fun isOverdue(task: LearnerTask, ok: Boolean, nowMs: Long): Boolean =
        !ok && task.dueAtMs != null && task.dueAtMs < nowMs

    /** Accessible text colour on a brand colour (`ink(hex)` in `konto.js:228`). */
    fun contrastInkArgb(hex: String?): Long {
        val clean = hex?.removePrefix("#")?.takeIf { it.length == 6 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F' } }
            ?: return 0xFFFFFFFFL
        val n = clean.toInt(16)
        fun linear(v: Int): Double {
            val c = v / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        val light = 0.2126 * linear((n shr 16) and 255) + 0.7152 * linear((n shr 8) and 255) + 0.0722 * linear(n and 255)
        return if (light > 0.179) {
            if ((light + 0.05) / 0.0638 >= 4.5) 0xFF14202EL else 0xFF000000L
        } else {
            0xFFFFFFFFL
        }
    }
}
