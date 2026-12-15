// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.loot

import dev.roxandi.manna.engine.domain.LootEntry
import dev.roxandi.manna.engine.domain.LootPool
import dev.roxandi.manna.engine.domain.LootTable
import dev.roxandi.manna.engine.machine.DropFacts
import dev.roxandi.quill.core.RandomSource

/**
 * Rolls a loot table once (R-LOOT-01). The result depends only on the table, the context and the stream: the same seed
 * gives the same list, before and after a restart (R-TIME-03). The runtime draws the stream of a drop with
 * [RandomSource.fork] and the key [LOOT_KEY]. The roller keeps no state, so one instance may roll the drops of many
 * threads.
 *
 * A roll is the `guaranteed` entries first, then `rolls` choices (R-LOOT-02). Each choice takes a pool by its
 * [LootPool.weight] among the pools whose `when` holds and which still have an eligible entry, then an entry by its
 * [LootEntry.weight] among the eligible entries of the pool (R-LOOT-03). An entry is eligible while its own `when`
 * holds and it is below its `unique` / `max` count (R-LOOT-04). An amount above the maximum stack becomes several
 * entries (R-LOOT-08); a nested table is rolled in the same stream, to a depth of [MAX_DEPTH] tables.
 */
public class LootRoller(
    private val context: LootContext,
) {
    /** The entries of [table] for the facts of one drop, drawn from [rand]. */
    public fun roll(
        table: LootTable,
        rand: RandomSource,
        facts: DropFacts,
    ): List<RolledEntry> = Roll(table, rand, context, facts).run()

    /** The entries of [table] for a drop that has no facts yet. */
    public fun roll(
        table: LootTable,
        rand: RandomSource,
    ): List<RolledEntry> = roll(table, rand, DropFacts())

    public companion object {
        /** The key of the stream of a drop that gives its loot (R-TIME-03). */
        public const val LOOT_KEY: Long = 1L

        /** Tables nested one inside the other, the outermost counted as 1 (R-LOOT-05). */
        public const val MAX_DEPTH: Int = 4
    }
}
