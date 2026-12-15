// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.domain.RevealOrder
import dev.roxandi.quill.core.RandomSource

private const val FIRST_DELAY_KEY = 1L
private const val SLOT_KEY = 2L
private const val ORDER_KEY = 3L
private const val DRAWN_KEY = 4L

/**
 * Builds the [RevealPlan] of a drop once, from the rolled loot and the settings (R-REV-01…R-REV-05).
 *
 * The order, the slots and the pauses of `waves` come from the stream of the plan, so one seed always gives one plan
 * (R-LOOT-01). Without a scale formula the plan fixes the delay of every item; with one, it keeps no delay and
 * [RevealRunner] draws each on a fresh snapshot (R-REV-07).
 */
public class RevealPlanner(
    private val settings: RevealSettings,
    private val random: RandomSource,
    /** Whether `scale` is a formula of the snapshot; then the delays are drawn at revealing. */
    private val drawn: Boolean = false,
) {
    /** The plan for the loot of a drop; an `instant` plan puts everything in one step (R-REV-09). */
    public fun plan(loot: List<RevealLoot>): RevealPlan {
        val items = order(loot)
        val waves = waves(items)
        val layout = layout(items.size, waves.filled)
        return RevealPlan(
            mode = settings.mode,
            items = items.zip(layout.slots) { item, slot -> item.copy(slot = slot) },
            openingPause = waves.opening,
            pauses = waves.pauses,
            slots = settings.slots,
            window = settings.slotRange,
            placeholders = layout.placeholderSlots,
            interval = settings.interval,
            firstDelay = settings.firstDelay,
            pace = pace(),
        )
    }

    private fun pace(): DelayPace? =
        when {
            settings.mode == RevealMode.INSTANT -> {
                DelayPace(intervalMillis = 0L, firstMillis = 0L)
            }

            drawn -> {
                null
            }

            else -> {
                val interval = sampleInterval(settings.interval, random.fork(FIRST_DELAY_KEY))
                val first =
                    settings.firstDelay?.let { sampleInterval(it, random.fork(FIRST_DELAY_KEY + DRAWN_KEY)) }
                DelayPace(intervalMillis = interval, firstMillis = first)
            }
        }

    /** R-REV-03: the items in the order of `order`, then the rare ones for `rare_last`. */
    private fun order(loot: List<RevealLoot>): List<RevealItem> {
        val items = loot.map { RevealItem(it.index, it.layer, it.name, it.amount, it.rarity) }
        val sorted =
            when (settings.order) {
                RevealOrder.AS_ROLLED -> items
                RevealOrder.RARITY_ASC -> items.sortedBy { rarityRank(it.rarity) }
                RevealOrder.RARITY_DESC -> items.sortedByDescending { rarityRank(it.rarity) }
                RevealOrder.RANDOM -> shuffle(items)
            }
        if (!settings.rareLast) return sorted
        val (common, rare) = sorted.partition { rarityRank(it.rarity) < rarityRank(RARE_RARITY) }
        return common + rare
    }

    // One draw per place rather than shuffled copies, so the stream is used the same way on every JVM.
    private fun shuffle(items: List<RevealItem>): List<RevealItem> {
        val rest = items.toMutableList()
        val stream = random.fork(ORDER_KEY)
        return List(items.size) { rest.removeAt(stream.nextInt(rest.size)) }
    }

    /**
     * R-REV-05: the pause before the reveal and the pause after every run of `waves`; without `waves` one wave of
     * everything. A `rest`, a missing count or a count beyond the loot is what is left.
     */
    private fun waves(items: List<RevealItem>): Waves {
        if (settings.waves.isEmpty()) return Waves(0L, emptyMap(), items.size)
        var opening = 0L
        var at = 0
        var ended = false
        val pauses = LinkedHashMap<Int, Long>()
        for (step in settings.waves) {
            val pause = step.pause
            if (pause != null) {
                // A pause after everything that is left comes after the last item, like any pause at the end.
                if (at == 0) opening += pause else pauses[at - 1] = (pauses[at - 1] ?: 0L) + pause
            } else if (!ended) {
                val count = if (step.rest) items.size - at else step.count ?: (items.size - at)
                at = (at + count.coerceAtLeast(0)).coerceAtMost(items.size)
                ended = at >= items.size
            }
        }
        return Waves(opening, pauses, at)
    }

    // R-REV-08: the loot of the last wave takes the free slots, so only what follows a full window waits for a take.
    private fun layout(
        items: Int,
        filled: Int,
    ): SlotLayout.Layout =
        SlotLayout.place(
            items = items,
            fill = filled,
            range = settings.slotRange,
            order = settings.slots,
            placeholders = SlotLayout.hasPlaceholders(settings.placeholders),
            placeholderCount = settings.slotsTotal,
            random = random.fork(SLOT_KEY),
        )

    private data class Waves(
        val opening: Long,
        val pauses: Map<Int, Long>,
        /** How many items the waves bound; without `waves` everything, so only what the window cannot hold waits. */
        val filled: Int,
    )
}
