// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.loot

import dev.roxandi.manna.engine.domain.LootEntry
import dev.roxandi.manna.engine.domain.LootPool
import dev.roxandi.manna.engine.domain.LootTable
import dev.roxandi.manna.engine.loot.LootFixtures.context
import dev.roxandi.manna.engine.loot.LootFixtures.entry
import dev.roxandi.manna.engine.loot.LootFixtures.pool
import dev.roxandi.quill.core.RandomSource
import dev.roxandi.quill.core.SeededRandom
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.of
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/**
 * The properties of the test plan (TESTING section 3): the count is in `rolls`, `unique` never repeats, `max` holds.
 * The limits count a table entry by its object, and `unique` / `max` mean one entry of a table, so the tables here give
 * every entry an index of its own: the guaranteed entry is `100`, apart from the pools.
 */
@OptIn(io.kotest.common.ExperimentalKotest::class)
class LootPropertyTest {
    private val config = PropTestConfig(seed = 20_261_211, iterations = 200)

    @Test
    @Tag("R-LOOT-02")
    fun `a roll gives between rolls and the size of the table in lines`() =
        tryRunAll { table ->
            val lines = roll(table, SEED)
            val most = table.guaranteed.size + table.pools.sumOf { it.entries.size } * table.rolls.last
            check(lines.size in table.rolls.first..most) { "a table of ${table.rolls} gave ${lines.size} lines" }
        }

    @Test
    @Tag("R-LOOT-04")
    fun `a unique entry never repeats`() =
        tryRunAll { table ->
            val unique = entriesOf(table).filter { it.unique }.map { it.index }
            val lines = roll(table, SEED + 1, MaxStackSize { 64 })
            unique.forEach { index -> check(lines.count { it.entryIndex == index } <= 1) { "unique $index repeated" } }
        }

    @Test
    @Tag("R-LOOT-04")
    fun `a max entry never passes its max`() =
        tryRunAll { table ->
            val lines = roll(table, SEED + 1, MaxStackSize { 64 })
            entriesOf(table).filter { !it.unique }.forEach { source ->
                val max = source.max
                if (max != null) {
                    val count = lines.count { it.entryIndex == source.index }
                    check(count <= max.coerceAtLeast(1)) { "entry ${source.index} came out $count times, max $max" }
                }
            }
        }

    @Test
    @Tag("R-TIME-03")
    fun `the same seed always gives the same lines`() =
        tryRunAll { table ->
            val seed = SEED + table.rolls.last + table.pools.size
            check(roll(table, seed) == roll(table, seed)) { "the roll of seed $seed differs from itself" }
        }

    @Test
    @Tag("R-LOOT-08")
    fun `the lines are numbered from zero, are not empty and fit the stack`() =
        tryRunAll { table ->
            val lines = roll(table, SEED)
            check(lines.map { it.index } == lines.indices.toList()) { "the lines are not numbered from zero" }
            check(lines.all { it.amount in 1..4 }) { "a line out of the stack of the case" }
        }

    /** Kotest 6 runs a property in a coroutine; a test blocks on it, and a failure keeps its own report. */
    private fun tryRunAll(block: (LootTable) -> Unit) {
        val outcome = runCatching { runBlocking { checkAll(config, rollTables) { table -> block(table) } } }
        outcome.exceptionOrNull()?.let { throw it }
    }

    private fun roll(
        table: LootTable,
        seed: Long,
        stack: MaxStackSize = context.maxStack,
    ): List<RolledEntry> =
        LootRoller(context.copy(maxStack = stack)).roll(table, SeededRandom(seed).fork(LootRoller.LOOT_KEY))

    private fun entriesOf(table: LootTable): List<LootEntry> = table.guaranteed + table.pools.flatMap { it.entries }

    private companion object {
        const val SEED = 101L

        val NAMES = listOf("minecraft:diamond", "minecraft:dirt", "minecraft:apple", "minecraft:emerald")

        /** The sources of the properties: sizes from the stream and a small stack, so that splits happen. */
        val context =
            context(
                items = LootItemSource { source, rand -> RolledItem(source.item?.format(), amount(source, rand)) },
                maxStack = MaxStackSize { 4 },
            )

        fun amount(
            source: LootEntry,
            rand: RandomSource,
        ): Int = source.amount.first + rand.nextInt(source.amount.count())

        /** Tables of small pools; counts, limits and sizes vary, so every property has something to bite on. */
        val rollTables: Arb<LootTable> = Arb.list(Arb.of(NAMES), 1..4).map(::tableOf)

        /** A table of [names]: pools of two entries and a guaranteed entry of the first item, above the pools. */
        fun tableOf(names: List<String>): LootTable {
            val entries = names.distinct().mapIndexed { position, name -> entryOf(position, name) }
            val pools: List<LootPool> = entries.chunked(2).map { pool(it) }
            return LootTable("prop", 0..6, listOf(guaranteedOf(entries)), pools)
        }

        /** `unique` for the apple, `max` 2 for the emerald, so that both limits have cases in every sample. */
        fun entryOf(
            position: Int,
            name: String,
        ): LootEntry =
            entry(
                index = position,
                item = name,
                amount = 1..8,
                weight = 1.0 + position,
                // `unique` and `max` limit an entry of a pool as well, which `countable` reads for every entry.
                unique = true,
                max = if (name == "minecraft:emerald") 2 else null,
            )

        /** The guaranteed copy keeps its `unique` off: `guaranteed` comes out once by itself (R-LOOT-02). */
        fun guaranteedOf(first: List<LootEntry>): LootEntry = first.first().copy(index = 7, unique = false)
    }
}
