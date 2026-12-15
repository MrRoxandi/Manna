// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.domain.SlotOrder
import dev.roxandi.quill.core.RandomSource

/**
 * Picks the slot of every item (R-REV-04): `random` takes a free slot, `sequential` the first free one, `spread` the
 * free one farthest from every taken slot. A free slot is one of the window that no earlier item took; the
 * placeholders are chosen after the items from what is left.
 */
internal object SlotLayout {
    /**
     * The slots of [items] items in a window of [range], plus the slots of the placeholders when [placeholders] is not
     * `none` and [placeholderCount] is positive. The first [fill] items claim their slot when the plan is made and the
     * rest keep [NO_SLOT], so they wait for a free slot (R-REV-08).
     */
    fun place(
        items: Int,
        fill: Int,
        range: IntRange,
        order: SlotOrder,
        placeholders: Boolean,
        placeholderCount: Int,
        random: RandomSource,
    ): Layout {
        val free = range.toMutableList()
        val slots = ArrayList<Int>(items)
        repeat(items) { index -> slots += if (index < fill) take(order, free, slots, random) else NO_SLOT }
        val placeholderSlots =
            if (placeholders) {
                List(minOf(placeholderCount, free.size)) { take(order, free, slots, random) }
            } else {
                emptyList()
            }
        return Layout(slots, placeholderSlots)
    }

    /** The placeholders `none`, a color pane or an item id; everything else is a color pane too. */
    fun hasPlaceholders(placeholders: String): Boolean = placeholders.trim().let { it.isNotEmpty() && it != "none" }

    private fun take(
        order: SlotOrder,
        free: MutableList<Int>,
        taken: List<Int>,
        random: RandomSource,
    ): Int {
        if (free.isEmpty()) return NO_SLOT
        val at =
            when (order) {
                SlotOrder.SEQUENTIAL -> 0
                SlotOrder.RANDOM -> random.nextInt(free.size)
                SlotOrder.SPREAD -> farthest(free, taken, random)
            }
        return free.removeAt(at)
    }

    // The farthest free slot from every taken one; among equal distances a draw decides, so no side is preferred.
    private fun farthest(
        free: List<Int>,
        taken: List<Int>,
        random: RandomSource,
    ): Int {
        if (taken.isEmpty()) return random.nextInt(free.size)
        val distances = free.map { slot -> taken.minOf { distance(slot, it) } }
        val farthest = distances.max()
        val candidates = distances.indices.filter { distances[it] == farthest }
        return candidates[random.nextInt(candidates.size)]
    }

    // A chest is a grid of nine: the distance across a row counts as two places, so a diagonal is far.
    private fun distance(
        first: Int,
        second: Int,
    ): Int {
        val columns = RevealSettings.SLOTS_PER_ROW
        val rows = Math.abs(first / columns - second / columns)
        val within = Math.abs(first % columns - second % columns)
        return rows * 2 + within
    }

    /** The item slots and the placeholder slots ([NO_SLOT] when nothing was free). */
    internal data class Layout(
        val slots: List<Int>,
        val placeholderSlots: List<Int>,
    )

    internal const val NO_SLOT = -1
}
