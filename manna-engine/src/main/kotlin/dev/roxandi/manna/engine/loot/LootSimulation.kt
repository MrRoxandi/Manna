// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.loot

import dev.roxandi.manna.engine.domain.LootTable
import dev.roxandi.manna.engine.machine.DropFacts
import dev.roxandi.quill.core.RandomSource

/** One line of the report of `simulate`: how often one entry or rarity came out, and how many items it gave. */
public data class LootFrequency(
    /** `guaranteed#<index>`, `entry#<index>` of the table, or the name of a rarity. */
    public val id: String,
    /** The samples in which it came out at least once. */
    public val samples: Int,
    /** The items it gave over the whole run, after splitting (R-LOOT-08). */
    public val items: Long,
    /** The share of the samples in which it came out. */
    public val ratio: Double,
)

/** The result of a simulation of [samples] rolls (R-LOOT-09): the same roll as in the game, counted. */
public data class LootReport(
    public val samples: Int,
    /** The average number of lines of one roll, after a stack is split (R-LOOT-08). */
    public val averageEntries: Double,
    /** The average number of items of one roll, after splitting (R-LOOT-08). */
    public val averageItems: Double,
    /** By table entry `index`, in the order of the table. */
    public val entries: List<LootFrequency>,
    public val rarities: List<LootFrequency>,
)

/**
 * A run of a whole table [samples] times on the facts of the moment, for `/manna loot roll` (R-LOOT-09). Every sample
 * takes its own stream, `simulate:<n>`, of [seed], so a run is reproducible and does not touch the streams of drops.
 * A table with a reward, an external or a nested source needs the fakes or the providers of those sources, as a roll
 * in the game does.
 */
public fun LootRoller.simulate(
    table: LootTable,
    samples: Int,
    facts: DropFacts = DropFacts(),
    seed: RandomSource,
): LootReport {
    require(samples > 0) { "samples must be positive: $samples" }
    val count = minOf(samples, MAX_LOOT_SAMPLES)
    val first = table.guaranteed + table.pools.flatMap { it.entries }
    val byEntry = IntArray(first.size)
    val itemsByEntry = LongArray(first.size)
    val byRarity = LinkedHashMap<String, Int>()
    val itemsByRarity = LinkedHashMap<String, Long>()
    var entriesTotal = 0L
    var itemsTotal = 0L
    repeat(count) { n ->
        val rolled = roll(table, seed.fork(SIMULATE_KEY xor n.toLong()), facts)
        val seen = HashSet<Int>()
        rolled.forEach { entry ->
            entriesTotal++
            itemsTotal += entry.amount
            val position = first.indexOfFirst { it.index == entry.entryIndex }
            if (position >= 0) {
                if (seen.add(position)) byEntry[position]++
                itemsByEntry[position] += entry.amount
            }
            byRarity.merge(entry.rarity, 1, Int::plus)
            itemsByRarity.merge(entry.rarity, entry.amount.toLong(), Long::plus)
        }
    }
    return LootReport(
        samples = count,
        averageEntries = entriesTotal.toDouble() / count,
        averageItems = itemsTotal.toDouble() / count,
        entries =
            first.mapIndexed { position, entry ->
                LootFrequency(
                    id = if (position < table.guaranteed.size) "guaranteed#${entry.index}" else "entry#${entry.index}",
                    samples = byEntry[position],
                    items = itemsByEntry[position],
                    ratio = byEntry[position].toDouble() / count,
                )
            },
        rarities =
            byRarity.keys.sorted().map { rarity ->
                LootFrequency(
                    id = rarity,
                    samples = byRarity.getValue(rarity),
                    items = itemsByRarity.getValue(rarity),
                    ratio = byRarity.getValue(rarity).toDouble() / count,
                )
            },
    )
}

/** The default number of samples of `/manna loot roll` (R-LOOT-09). */
public const val DEFAULT_LOOT_SAMPLES: Int = 1_000

/** A run longer than this is cut; a hundred thousand draws already show a share to a fraction of a percent. */
public const val MAX_LOOT_SAMPLES: Int = 100_000

private const val SIMULATE_KEY = 0x5EEDL
