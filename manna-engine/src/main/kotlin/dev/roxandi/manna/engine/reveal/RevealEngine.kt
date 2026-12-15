// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.domain.RevealClock
import dev.roxandi.manna.engine.limit.AnomalyDetector
import dev.roxandi.manna.engine.limit.AnomalyFlag
import dev.roxandi.manna.engine.limit.DenyReason
import dev.roxandi.manna.engine.limit.PlayerHistory
import dev.roxandi.manna.engine.limit.TakeDecision
import dev.roxandi.manna.engine.limit.TakeEvent
import dev.roxandi.manna.engine.limit.TakeLimiter
import dev.roxandi.quill.core.RandomSource

/** What happened to the reveal at one call of [RevealEngine.step]. */
public data class RevealStep(
    /** The items that appeared, in order. */
    public val revealed: List<RevealItem>,
    /** The items taken, in the order of the attempts. */
    public val taken: List<Taken>,
    /** The takes refused, in the order of the attempts. */
    public val denied: List<Refused>,
    /** The anomaly flags raised first at this step (R-AUD-03): once per player and flag in the whole drop. */
    public val flagged: Map<String, Set<AnomalyFlag>>,
) {
    public val isEmpty: Boolean
        get() = revealed.isEmpty() && taken.isEmpty() && denied.isEmpty() && flagged.isEmpty()
}

/** One take: who took what, and how long after it appeared (R-AUD-01). */
public data class Taken(
    public val player: String,
    public val item: RevealItem,
    public val reactionMs: Long,
)

/** One refusal: who was refused, on which slot, and why (R-PROT-05). */
public data class Refused(
    public val player: String,
    public val slot: Int,
    public val reason: DenyReason,
)

/** An item that sits in a slot and can be taken (R-PROT-06). */
public data class PlacedItem(
    public val item: RevealItem,
    /** The moment it appeared, in the milliseconds of the [RevealEngine]. */
    public val shownAt: Long,
)

/** A click on [slot] by [player], at [at] milliseconds of the [RevealEngine]. */
public data class Attempt(
    public val player: String,
    public val slot: Int,
    public val at: Long,
)

/**
 * The revealing of one drop (R-REV, R-PROT-05, R-AUD-02): the plan on its clock, the slots the items wait for, the
 * limits of taking and the anomalies of every player. It has no clock of its own: [step] receives the moment, and the
 * unpaused time since the previous one is what the plan counts. Not thread safe: one drop runs on one thread.
 */
public class RevealEngine(
    private val plan: RevealPlan,
    private val clock: RevealClock,
    scale: RevealScale,
    random: RandomSource,
    private val limiter: TakeLimiter = TakeLimiter(),
    private val anomalies: AnomalyDetector = AnomalyDetector(),
) {
    private val runner = RevealRunner(plan, clock, scale, random)

    /** Every item that appeared and was not taken, by its slot (R-PROT-06). */
    public val slots: MutableMap<Int, PlacedItem> = LinkedHashMap()

    /** The history of every player in this drop. */
    public val history: MutableMap<String, PlayerHistory> = LinkedHashMap()

    /** The first moment seen by [step], where the revealing starts. */
    private var first = true
    private var started = 0L
    private var last = 0L

    /** Whether the whole plan appeared. */
    public val finished: Boolean get() = runner.finished

    /**
     * Moves the reveal to [at] and applies the clicks, which come after the items they click on. [facts] give the
     * speed and the pause of the clock. A click on a slot without an item is refused for `reaction`.
     *
     * The plan counts from the first [at]: an item due then appears at that first call and a plan whose first item
     * waits longer needs the time added to the same moment.
     */
    public fun step(
        at: Long,
        facts: RevealFacts,
        takes: List<Attempt> = emptyList(),
    ): RevealStep {
        require(at >= 0) { "time cannot be negative: $at" }
        require(first || at >= last) { "time cannot go back: $at < $last" }
        val passed =
            if (first) {
                started = 0L
                last = at
                first = false
                at
            } else {
                (at - last).also { last = at }
            }
        val appeared = runner.advance(passed, facts).toMutableList()
        appeared.forEach { slots[it.item.slot] = PlacedItem(it.item, started + it.realMillis) }
        cleanPending()
        val taken = ArrayList<Taken>()
        val denied = ArrayList<Refused>()
        val flagged = LinkedHashMap<String, Set<AnomalyFlag>>()
        for (attempt in takes) {
            click(attempt, appeared, taken, denied, flagged)
        }
        return RevealStep(appeared.map { it.item }, taken, denied, flagged)
    }

    private fun click(
        attempt: Attempt,
        appeared: MutableList<RevealedItem>,
        taken: MutableList<Taken>,
        denied: MutableList<Refused>,
        flagged: MutableMap<String, Set<AnomalyFlag>>,
    ) {
        val item = slots[attempt.slot]
        if (item == null) {
            denied += Refused(attempt.player, attempt.slot, DenyReason.REACTION)
            return
        }
        when (val decision = limiter.take(attempt.player, attempt.at, item.shownAt)) {
            TakeDecision.Allow -> {
                slots.remove(attempt.slot)
                waitForSlot(attempt.slot)?.let { appeared += it }
                val reaction = attempt.at - item.shownAt
                val player = history.getOrPut(attempt.player) { PlayerHistory() }
                val next = anomalies.take(player, TakeEvent(attempt.at, reaction))
                history[attempt.player] = next
                taken += Taken(attempt.player, item.item, reaction)
                flag(attempt.player, next, flagged)
            }

            is TakeDecision.Deny -> {
                denied += Refused(attempt.player, attempt.slot, decision.reason)
                val player = history.getOrPut(attempt.player) { PlayerHistory() }
                val next = anomalies.denied(player)
                history[attempt.player] = next
                flag(attempt.player, next, flagged)
            }
        }
    }

    private fun flag(
        player: String,
        history: PlayerHistory,
        flagged: MutableMap<String, Set<AnomalyFlag>>,
    ) {
        val fresh = history.flags - earlier(player)
        if (fresh.isEmpty()) return
        flagged[player] = fresh
        announced.getOrPut(player) { HashSet() } += fresh
    }

    // The flags a player already had before this engine raised any (a restored history).
    private val announced: MutableMap<String, MutableSet<AnomalyFlag>> = HashMap()

    private fun earlier(player: String): Set<AnomalyFlag> = announced.getOrPut(player) { HashSet() }

    // The items that were waiting for a free slot keep their slot out of the map until they appear (R-REV-08).
    private fun cleanPending() {
        runner.pending.values.forEach { slots.remove(it.item.slot) }
    }

    // R-REV-08: the item that waits for the freed slot takes it, so it appears where the take was.
    private fun waitForSlot(slot: Int): RevealedItem? {
        val item = runner.waitForSlot(slot) ?: return null
        slots[item.item.slot] = PlacedItem(item.item, started + item.realMillis)
        return item
    }
}
