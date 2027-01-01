package com.deutschklinik.core.grammar

import kotlin.random.Random

/** A1 chapter 3, version 1. Each item can supply one piece of evidence in this session. */
data class LivNumberPractice(
    val alternate: Boolean = Random.nextBoolean(),
    val phase: Phase = Phase.Ready,
    val first: Map<String, Boolean> = emptyMap(),
) {
    enum class Phase { Ready, Probe, Offer, Compare, Transfer, Summary, Dismissed }
    enum class Focus { Singular, Plural, Both }
    data class Prompt(val id: String, val stem: String, val plural: Boolean) {
        val verb get() = if (plural) "sind" else "ist"
        val solution get() = stem.replace("___", verb)
    }

    companion object {
        val probes = listOf(
            Prompt("book", "Das ___ ein Buch.", false),
            Prompt("apples", "Das ___ zwei Äpfel.", true),
            Prompt("balls", "Das ___ drei Bälle.", true),
            Prompt("bottle", "Das ___ eine Flasche.", false),
        )
    }

    val focus: Focus? get() {
        val misses = probes.filter { first[it.id] == false }
        val singular = misses.count { !it.plural } >= 2
        val plural = misses.count { it.plural } >= 2
        return when {
            singular && plural -> Focus.Both
            singular -> Focus.Singular
            plural -> Focus.Plural
            else -> null
        }
    }

    val counts get() = if (focus == Focus.Singular) listOf(2, 1) else listOf(1, 2)
    val checks get() = listOf(
        Prompt("table", if (alternate) "Auf dem Tisch ___ drei Eier." else "Auf dem Tisch ___ ein Ei.", alternate),
        Prompt("basket", if (alternate) "Im Korb ___ eine Birne." else "Im Korb ___ zwei Birnen.", !alternate),
    )
    val round get() = if (phase == Phase.Transfer || (phase == Phase.Summary && focus != null)) checks else probes
    val question get() = if (phase == Phase.Probe || phase == Phase.Transfer) round.firstOrNull { it.id !in first } else null

    fun advance(): LivNumberPractice = when (phase) {
        Phase.Ready -> copy(phase = Phase.Probe)
        Phase.Offer -> copy(phase = Phase.Compare)
        Phase.Compare -> copy(phase = Phase.Transfer)
        else -> this
    }

    fun answer(id: String, verb: String): LivNumberPractice {
        val item = question ?: return this
        if (id != item.id || (verb != "ist" && verb != "sind")) return this
        val next = copy(first = first + (id to (verb == item.verb)))
        if (next.question != null) return next
        return next.copy(phase = if (phase == Phase.Probe && next.focus != null) Phase.Offer else Phase.Summary)
    }

    fun dismiss() = copy(phase = Phase.Dismissed)
}
