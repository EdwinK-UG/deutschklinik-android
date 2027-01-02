package com.deutschklinik.core.grammar

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.random.Random

@Serializable
data class LivTopic(
    val id: Int, val file: Int, val skill: String, val scene: String,
    val title: List<String>, val tip: List<String>, val words: List<String>,
    val examples: List<String>, val stems: List<String>,
) {
    companion object {
        val sides = listOf(0, 1, 1, 0, 0, 1, 0, 1)
        private val scenes = setOf("cups", "apples", "people", "light", "clock", "route", "roles", "contrast", "order", "join", "ending")
        @Serializable private data class Catalog(val v: Int, val topics: List<LivTopic>)

        fun read(source: String): Map<Int, LivTopic> {
            val doc = Json.decodeFromString<Catalog>(source)
            val all = doc.topics
            require(doc.v == 2 && all.size in 1..100 && all.distinctBy { it.id }.size == all.size &&
                all.distinctBy { it.skill }.size == all.size && all.distinctBy { it.file }.size == all.size)
            for (t in all) {
                require(t.scene in scenes && t.skill.matches(Regex("[a-z0-9.]+")) && t.id > 0 && t.file > 0)
                require(listOf(t.title, t.tip, t.examples, t.words).all { it.size == 2 } &&
                    t.words.distinct().size == 2 && t.stems.size == 8 && t.stems.distinct().size == 8)
                require((t.examples + t.stems).all { s -> s.count { it == '_' } == 1 })
                require((t.title + t.tip + t.words + t.examples + t.stems).all { s ->
                    s.isNotBlank() && s.length <= 240 && s.none { it < ' ' || it == '<' || it == '>' }
                })
            }
            return all.associateBy { it.id }
        }
    }
    fun solution(i: Int) = stems[i].replace("_", words[sides[i]])
}

/** Only the due date is stored, never grades, answers or a transcript. */
enum class LivReview {
    None, Waiting, Due;
    companion object {
        const val DAY = 86_400_000L
        fun status(at: Long?, now: Long): LivReview = when {
            at == null || at > now + 2 * DAY || at <= now - 5 * DAY -> None
            at > now -> Waiting
            else -> Due
        }
    }
}

/** Immutable and chapter-local. Do not resubmit the course's results from here. */
data class LivVisualPractice(
    val topic: LivTopic, val reverse: Boolean = Random.nextBoolean(),
    val phase: Phase = Phase.Ready, val round: List<Int> = emptyList(),
    val choices: Map<Int, Boolean> = emptyMap(), val evidence: Map<String, Int> = emptyMap(),
    val later: Boolean = false,
) {
    enum class Phase { Ready, Probe, Offer, Compare, Check, Summary, Dismissed }
    // Only opposite answers count. -1 permanently closes a correct, blank or assisted row.
    val focus: Int? get() {
        val a = evidence.values.count { it == 0 } >= 2
        val b = evidence.values.count { it == 1 } >= 2
        return when { a && b -> 2; a -> 0; b -> 1; else -> null }
    }
    val order get() = if (focus == 0) listOf(1, 0) else listOf(0, 1)
    val current get() = if (phase == Phase.Probe || phase == Phase.Check) round.firstOrNull { it !in choices } else null
    private fun norm(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")
    private fun record(stem: String, side: Int, choice: Int): LivVisualPractice {
        val key = norm(stem)
        if (key.isBlank() || key in evidence) return this
        return copy(evidence = evidence + (key to if (choice == 1 - side) side else -1))
    }

    fun observe(s: ExerciseSession): LivVisualPractice {
        if (phase != Phase.Ready || s.outcome !in listOf(ExerciseSession.Outcome.Counted, ExerciseSession.Outcome.Shown)) return this
        val words = topic.words.map(::norm)
        var p = this
        for ((i, item) in s.items.withIndex()) {
            val right: String
            val stem: String
            when (item) {
                is Item.Choice -> {
                    right = item.picks.singleOrNull()?.right ?: continue
                    stem = item.raw.replace(Regex("\\(\\([^)]*\\)\\)"), "_")
                }
                is Item.Fill -> {
                    val gap = item.gaps.singleOrNull() ?: continue
                    if (gap.hint != null || item.lead != null) continue
                    right = gap.ok.singleOrNull() ?: continue
                    stem = item.raw.replace(Regex("\\[\\[[^]]*]]"), "_")
                }
                else -> continue
            }
            val side = words.indexOf(norm(right))
            if (side < 0) continue
            val r = s.result?.items?.getOrNull(i)
            val picked = if (s.shown || r == null || r.empty || r.ok) -1 else words.indexOf(norm(r.given))
            p = p.record(stem, side, picked)
        }
        return p
    }

    fun start(example: Boolean = false, review: Boolean = false): LivVisualPractice = when {
        phase != Phase.Ready -> this
        review -> copy(phase = Phase.Check, round = if (reverse) listOf(7,6) else listOf(6,7), later = true)
        example || focus != null -> copy(phase = Phase.Compare)
        else -> copy(phase = Phase.Probe, round = listOf(0,1,2,3))
    }
    fun answer(i: Int, choice: Int): LivVisualPractice {
        if (current != i || choice !in 0..1) return this
        val right = LivTopic.sides[i]
        val p = if (phase == Phase.Probe) record(topic.stems[i], right, choice) else this
        val next = p.copy(choices = choices + (i to (right == choice)))
        if (next.current != null) return next
        return next.copy(phase = if (phase == Phase.Probe && next.focus != null) Phase.Offer else Phase.Summary)
    }
    fun advance() = when (phase) {
        Phase.Offer -> copy(phase = Phase.Compare)
        Phase.Compare -> copy(phase = Phase.Check, round = if (reverse) listOf(5,4) else listOf(4,5))
        else -> this
    }
    fun dismiss() = LivVisualPractice(topic, reverse, Phase.Dismissed)
}
