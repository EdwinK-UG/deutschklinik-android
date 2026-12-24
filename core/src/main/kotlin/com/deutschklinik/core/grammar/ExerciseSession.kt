package com.deutschklinik.core.grammar

import com.deutschklinik.core.JsText

/** One exercise card between "Prüfen", "Lösung zeigen" and "Neu" (`exState`, `check`, `show`, `reset`). */
data class ExerciseSession(
    val exercise: Exercise,
    val items: List<Item>,
    val answers: List<Answer>,
    /** `match`: the right halves in the order shown. */
    val options: List<String> = emptyList(),
    val result: Grader.Result? = null,
    /** Items whose mark is still shown; changing an answer removes its mark. */
    val marked: Set<Int> = emptySet(),
    val shown: Boolean = false,
    val checked: Boolean = false,
    val outcome: Outcome = Outcome.None,
    /** What stood there before the solution was shown. */
    val own: List<Answer> = emptyList(),
) {
    enum class Outcome { None, Nothing, NotCounted, Counted, Shown }

    val canShow: Boolean get() = checked && !shown

    fun answer(i: Int, a: Answer): ExerciseSession =
        if (shown || i !in answers.indices) this else copy(answers = answers.toMutableList().also { it[i] = a }, marked = marked - i)

    fun check(pass: Double): ExerciseSession {
        val r = Grader.grade(exercise, items, answers, options, pass)
        return when {
            r.empty -> copy(outcome = Outcome.Nothing)
            shown -> copy(result = r, outcome = Outcome.NotCounted)
            else -> copy(result = r, marked = items.indices.toSet(), checked = true, outcome = Outcome.Counted)
        }
    }

    fun show(): ExerciseSession = copy(shown = true, own = answers, answers = items.mapIndexed { i, it -> Grader.solved(it, answers[i], options) }, outcome = Outcome.Shown)

    companion object {
        fun start(x: Exercise, raw: List<RawItem> = x.items): ExerciseSession {
            val items = x.parsed(raw)
            return ExerciseSession(x, items, items.map { Answer.empty(it) }, items.filterIsInstance<Item.Match>().map { it.right }.shuffled())
        }
    }
}

/** One stored attempt at an exercise, as in the website's `gr_results` and the table `grammar_results`. */
@kotlinx.serialization.Serializable
data class Attempt(
    val aid: String = "",
    val uid: String? = null,
    val ch: Int,
    val ex: String,
    val score: Int,
    val total: Int,
    val passed: Boolean,
    /** Milliseconds since 1970. */
    val at: Long,
    val ans: List<String>? = null,
    val sent: Boolean = false,
) {
    val ratio: Double get() = if (total > 0) score.toDouble() / total else 0.0
    val percent: Int get() = JsText.percent(score, total)
    val legacyKey: String get() = "$ch|$ex|$at"
    val key: String get() = aid.ifEmpty { legacyKey }
}
