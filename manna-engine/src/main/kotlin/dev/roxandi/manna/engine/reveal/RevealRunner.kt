// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.domain.RevealClock
import dev.roxandi.quill.core.RandomSource

private const val DRAWN_KEY_OFFSET = 1L
private const val MIN_DELAY = 50L

/**
 * Applies a [RevealPlan] in real time (R-REV-06…R-REV-09). It holds no clock: the caller says how much unpaused time
 * passed since the last call, so a paused reveal neither loses nor accumulates time (R-REV-06).
 *
 * With a fixed pace the moments of the items come from the plan. With a scale formula each delay is drawn when its item
 * starts, on the snapshot of that moment (R-REV-07). A pause of `waves` is a delay of its own and the clock does not
 * pause it; neither does the clock pause the waiting for a free slot (R-REV-08).
 */
public class RevealRunner(
    private val plan: RevealPlan,
    private val clock: RevealClock,
    private val scale: RevealScale,
    private val random: RandomSource,
) {
    /** Unpaused time of the reveal at the last call. */
    private var elapsed = 0L

    /** Real time of the reveal, paused time included. */
    private var real = 0L

    /** The next item of the plan. */
    public var next: Int = 0
        private set

    /** The items that appeared, in order. */
    public val revealed: MutableList<RevealedItem> = ArrayList()

    /** The slots of the items that appeared and were not taken yet. */
    private val held: MutableSet<Int> = HashSet()

    /** The items that came due with no free slot, by their position; they take a slot when one frees (R-REV-08). */
    public val pending: MutableMap<Int, RevealedItem> = LinkedHashMap()

    /** Whether every item appeared. */
    public val finished: Boolean get() = next >= plan.size && pending.isEmpty()

    /** Whether the clock is paused now; only `while_viewed` and `while_near` pause (R-REV-06). */
    public fun isPaused(facts: RevealFacts): Boolean =
        when (clock) {
            RevealClock.ALWAYS -> false
            RevealClock.WHILE_VIEWED -> facts.viewers <= 0
            RevealClock.WHILE_NEAR -> facts.nearby <= 0
        }

    /**
     * Moves the reveal [passedMillis] of unpaused time and returns the items that appeared, in order. Unpaused time
     * counts through a clock pause, so when the pause ends the reveal goes on as if it never happened.
     */
    public fun advance(
        passedMillis: Long,
        facts: RevealFacts,
    ): List<RevealedItem> {
        require(passedMillis >= 0) { "time cannot go back: $passedMillis" }
        real += passedMillis
        return when {
            plan.instant -> {
                instant()
            }

            isPaused(facts) -> {
                emptyList()
            }

            else -> {
                elapsed += passedMillis
                val out = ArrayList<RevealedItem>()
                while (next < plan.size) {
                    val due = dueMoment(next, facts)
                    if (elapsed < due) break
                    val placed = place(next, plan.items[next], due, real)
                    if (placed.item.slot != NO_SLOT) out += placed
                    next++
                }
                out
            }
        }
    }

    /**
     * An item that came due with no free slot appears in [slot], which is free now (R-REV-08). The item that stands in
     * that slot in the plan goes first; otherwise the oldest waiting one takes the slot. Null when nothing waits.
     */
    public fun waitForSlot(slot: Int): RevealedItem? {
        val waiting = pending.values.firstOrNull { it.item.slot == slot } ?: pending.values.firstOrNull() ?: return null
        pending.remove(waiting.at)
        held += slot
        val placed = waiting.copy(item = waiting.item.copy(slot = slot), realMillis = real)
        revealed += placed
        return placed
    }

    // R-REV-09: every item appears at once.
    private fun instant(): List<RevealedItem> {
        val out = ArrayList<RevealedItem>()
        while (next < plan.size) {
            out += place(next, plan.items[next], elapsed, real)
            next++
        }
        return out
    }

    // The unpaused moment of item [at]: of the plan, or drawn on the snapshot of its moment (R-REV-07).
    private fun dueMoment(
        at: Int,
        facts: RevealFacts,
    ): Long {
        if (plan.pace != null) return plan.fixedMoments(0L)[at]
        val spec = if (at == 0) plan.firstDelay ?: plan.interval else plan.interval
        val drawn = sampleInterval(spec, random.fork(DRAWN_KEY_OFFSET))
        val speed = scale.evaluate(facts).takeIf { it > 0.0 && it.isFinite() } ?: SCALE_FALLBACK
        return (drawnMoments[at - 1] ?: 0L) + Math.round(drawn / speed).coerceAtLeast(MIN_DELAY)
    }

    /** The drawn moment of each item, so the next draw starts where the previous one ended. */
    private val drawnMoments = HashMap<Int, Long>()

    // R-REV-08: an item the plan could not place waits for a slot; the items after it do not overtake it.
    private fun place(
        at: Int,
        item: RevealItem,
        due: Long,
        shown: Long,
    ): RevealedItem {
        drawnMoments[at] = due
        if (item.slot == NO_SLOT) {
            val waiting = RevealedItem(at, item, due, shown)
            pending[at] = waiting
            return waiting
        }
        held += item.slot
        val placed = RevealedItem(at, item, due, shown)
        revealed += placed
        return placed
    }
}

/** One item that appeared, and when. */
public data class RevealedItem(
    /** The position of the item in the plan. */
    public val at: Int,
    public val item: RevealItem,
    /** Unpaused milliseconds from the start of the revealing to the moment the item came due. */
    public val dueMillis: Long,
    /** Real milliseconds from the start of the revealing to the same moment, pauses included (R-AUD-01). */
    public val realMillis: Long,
)
