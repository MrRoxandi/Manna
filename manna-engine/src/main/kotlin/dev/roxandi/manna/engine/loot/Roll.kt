// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.loot

import dev.roxandi.manna.engine.domain.LootEntry
import dev.roxandi.manna.engine.domain.LootPool
import dev.roxandi.manna.engine.domain.LootSource
import dev.roxandi.manna.engine.domain.LootTable
import dev.roxandi.manna.engine.machine.DropFacts
import dev.roxandi.quill.core.RandomSource

/** The name of a table written at the place of its use: such a table has no id (DSL section 4). */
internal const val ANONYMOUS_TABLE: String = "loot"

/** The name of the guaranteed part of a table. */
internal const val GUARANTEED: String = "guaranteed"

/** What a pool pick returns when no pool of the table can give an entry. */
internal const val NO_POOL: Int = -1

/**
 * One roll of a table (R-LOOT-01). Every choice draws at fixed positions of the stream, so a pool or an entry that
 * comes in or out of the rolling, such as one below its `max` (R-LOOT-04), does not shift the draws of the others.
 */
internal class Roll(
    private val root: LootTable,
    private val rand: RandomSource,
    private val context: LootContext,
    private val facts: DropFacts,
) {
    /** The entries rolled so far, in the order of the roll. */
    private val gathered = ArrayList<Committed>()

    /** The number of rolls of each table entry, for `unique` and `max` (R-LOOT-04). */
    private val counts = HashMap<LootEntry, Int>()

    /** The path of tables and pools, for the name of a pool and for the message of a cycle. */
    private val path = TablePath(root.id ?: ANONYMOUS_TABLE)

    /** The draws of the stream: a pool window, an entry pick and the draws of the item sources. */
    private val draws = RollDraws(rand)

    fun run(): List<RolledEntry> {
        val rolls = draws.pick(root.rolls)
        root.guaranteed.forEach { add(it, GUARANTEED) }
        repeat(rolls) { choose(root) }
        return RolledLines(gathered, context, rand).lines()
    }

    /** One choice of a pool and then of an entry inside it (R-LOOT-03). */
    private fun choose(table: LootTable) {
        val window = draws.pick(draws.rangeWindow)
        val poolIndex = poolAt(table, window)
        if (poolIndex == NO_POOL) return
        add(entryAt(table.pools[poolIndex], window), "${path.current}#$poolIndex")
    }

    private fun poolAt(
        table: LootTable,
        window: Int,
    ): Int {
        val open = table.pools.indices.filter { canGive(table.pools[it]) }
        if (open.isEmpty()) return NO_POOL
        return draws.pickWeighted(open, window) { table.pools[it].weight }
    }

    private fun entryAt(
        pool: LootPool,
        window: Int,
    ): LootEntry = draws.pickWeighted(pool.entries.filter(::countable), window) { it.weight }

    /** Records one roll of [entry] and gathers what its source gives (R-LOOT-05). */
    private fun add(
        entry: LootEntry,
        pool: String,
    ) {
        counts.merge(entry, 1, Int::plus)
        when (entry.source) {
            LootSource.ITEM, LootSource.BYTES -> gathered += Gathered(context).item(entry, pool, rand)

            LootSource.TABLE -> gathered += Gathered(context).external(entry, pool, rand)

            LootSource.LOOT -> descend(entry.loot.orEmpty(), pool)

            LootSource.REWARD -> gathered += Gathered(context).reward(entry, pool)

            // An entry without a source, or with several, is warned about at compilation (MN-LOOT-004).
            LootSource.NONE, LootSource.AMBIGUOUS -> Unit
        }
    }

    /** Rolls a `loot:` entry as a whole table of its own (R-LOOT-05). */
    private fun descend(
        id: String,
        pool: String,
    ) {
        val table = context.nested.table(id)
        val outer = path.current
        path.current = path.into(pool, table)
        table.guaranteed.forEach { add(it, GUARANTEED) }
        repeat(draws.pick(table.rolls)) { choose(table) }
        path.current = outer
    }

    /** Whether [pool] may give an entry now: its `when` holds and an entry of it is still countable (R-LOOT-03). */
    private fun canGive(pool: LootPool): Boolean =
        context.whenCondition.test(pool.whenCondition, facts) && pool.entries.any(::countable)

    /** An entry of the pool whose `when` holds and whose `unique` / `max` count is not reached (R-LOOT-04). */
    private fun countable(entry: LootEntry): Boolean {
        val limit =
            when {
                entry.unique -> 1
                else -> entry.max?.coerceAtLeast(1) ?: Int.MAX_VALUE
            }
        return context.whenCondition.test(entry.whenCondition, facts) && (counts[entry] ?: 0) < limit
    }
}

/**
 * Where a roll is: the id of the outermost table, then the path of each table nested in a pool, such as
 * `legendary#2` or `legendary#2/extra#0`. A level below [LootRoller.MAX_DEPTH] means a table that contains itself,
 * which the content pipeline rejects (MN-REF-002).
 */
internal class TablePath(
    initial: String,
) {
    /** The current path; a pool of the current table is named by it and the position of the pool. */
    var current: String = initial

    /** The path of a table nested at [pool], checked against [LootRoller.MAX_DEPTH]. */
    fun into(
        pool: String,
        nested: LootTable,
    ): String {
        val depth = current.count { it == '#' } + 1
        require(depth < LootRoller.MAX_DEPTH) {
            "loot tables nest deeper than ${LootRoller.MAX_DEPTH}: $pool/loot:${nested.id.orEmpty()}"
        }
        return pool
    }

    private companion object {
        /** The separator between a table path and the position of its pool. */
        const val SEPARATOR = '#'
    }
}

/**
 * The draws of one stream that the choices of a roll make: a number in a range, a weighted pick, and the draws the item
 * sources take for themselves through [random].
 */
internal class RollDraws(
    val random: RandomSource,
) {
    /** The first draw of a choice: a window of this many values that spreads the picks evenly. */
    val rangeWindow: IntRange = 0..9

    fun pick(range: IntRange): Int = range.first + random.nextInt(range.count())

    /** The draw of a choice: every weight keeps its share because a choice takes one window of ten, drawn evenly. */
    fun <T> pickWeighted(
        candidates: List<T>,
        window: Int,
        weight: (T) -> Double,
    ): T {
        var point = (window + random.nextDouble()) / rangeWindow.count() * candidates.sumOf(weight)
        candidates.forEach { candidate ->
            point -= weight(candidate)
            if (point < 0.0) return candidate
        }
        return candidates.last()
    }
}

/** One entry of the roll whose amount may still be split (R-LOOT-08). */
internal data class Committed(
    val entry: LootEntry,
    val pool: String,
    val origin: LootOrigin,
    val item: RolledItem,
)

/** Starts a line of the roll for each source, as R-LOOT-05 lists them. */
internal class Gathered(
    private val context: LootContext,
) {
    /** An `item:` or `bytes:` entry takes its item from the registered provider. */
    fun item(
        entry: LootEntry,
        pool: String,
        rand: RandomSource,
    ): Committed {
        val item = context.items.resolve(entry, rand)
        return Committed(entry, pool, LootOrigin.Item(entry.item?.format(), item.bytes), item)
    }

    /** A `table:` entry gives the items of an external table, from none to any number, each an entry of its own. */
    fun external(
        entry: LootEntry,
        pool: String,
        rand: RandomSource,
    ): List<Committed> =
        context.external.roll(entry.table.orEmpty(), rand).map {
            Committed(entry, pool, LootOrigin.Table, it)
        }

    /** A `reward:` entry is kept as a reference to be run when it is taken (R-LOOT-06). */
    fun reward(
        entry: LootEntry,
        pool: String,
    ): Committed = Committed(entry, pool, LootOrigin.Reward(context.reward(entry)), RolledItem.REWARD)
}

/**
 * Turns the entries of a roll into the lines of the reveal plan: an amount above the maximum stack becomes several
 * entries, each no larger than the stack, with the remainder on one of them (R-LOOT-08). A reward keeps its reference
 * and is never split.
 */
internal class RolledLines(
    private val gathered: List<Committed>,
    private val context: LootContext,
    rand: RandomSource,
) {
    /** The draw that spreads the parts of a split stack over the lines; it follows the item source of the entry. */
    private val spread = RollDraws(rand)

    /** The lines, numbered from zero, each with a share of its source no larger than the maximum stack. */
    fun lines(): List<RolledEntry> = gathered.flatMap(::commit).mapIndexed { index, entry -> entry.copy(index = index) }

    private fun commit(it: Committed): List<RolledEntry> {
        if (it.origin is LootOrigin.Reward) return listOf(rolled(it, it.item))
        val id = it.item.itemId
        val size = if (id != null) context.maxStack.of(id) else context.maxStack.ofBytes(it.item.bytes.orEmpty())
        val stack = size.coerceAtLeast(1)
        return split(it.item.amount, stack).map { part -> rolled(it, it.item.copy(amount = part)) }
    }

    private fun rolled(
        it: Committed,
        item: RolledItem,
    ): RolledEntry =
        RolledEntry(
            index = 0,
            entryIndex = it.entry.index,
            pool = it.pool,
            origin = it.origin,
            itemId = item.itemId,
            amount = item.amount,
            bytes = item.bytes,
            rarity = it.entry.rarity,
            name = it.entry.name,
            lore = it.entry.lore,
            enchant = it.entry.enchant,
        )

    /** The parts of [amount], no larger than [stack], with the remainder on one of them. */
    private fun split(
        amount: Int,
        stack: Int,
    ): List<Int> {
        if (amount <= stack) return listOf(amount)
        val parts = ArrayList<Int>(amount / stack + 1)
        var left = amount
        while (left > 0) {
            parts += minOf(stack, left)
            left -= stack
            // The remainder goes to a random place among the parts, so the first line is not always full.
            if (left in 1 until stack && spread.pick(0..1) == 1) {
                parts.add(spread.pick(0..parts.size), left)
                left = 0
            }
        }
        return parts
    }
}
