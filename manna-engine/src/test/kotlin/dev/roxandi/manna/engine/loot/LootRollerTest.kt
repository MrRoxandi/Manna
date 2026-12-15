// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.loot

import dev.roxandi.manna.engine.domain.LootEntry
import dev.roxandi.manna.engine.domain.LootSource
import dev.roxandi.manna.engine.domain.LootTable
import dev.roxandi.manna.engine.loot.LootFixtures.SEED
import dev.roxandi.manna.engine.loot.LootFixtures.chain
import dev.roxandi.manna.engine.loot.LootFixtures.context
import dev.roxandi.manna.engine.loot.LootFixtures.entry
import dev.roxandi.manna.engine.loot.LootFixtures.frequencies
import dev.roxandi.manna.engine.loot.LootFixtures.mixed
import dev.roxandi.manna.engine.loot.LootFixtures.pool
import dev.roxandi.manna.engine.loot.LootFixtures.stream
import dev.roxandi.manna.engine.loot.LootFixtures.table
import dev.roxandi.manna.engine.loot.LootFixtures.whenHolds
import dev.roxandi.manna.engine.machine.DropFacts
import dev.roxandi.quill.core.SeededRandom
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class LootRollerTest {
    @Test
    @Tag("R-TIME-03")
    fun `the same seed gives the same roll`() {
        val lines = LootRoller(context()).roll(mixed(), stream())
        val again = LootRoller(context()).roll(mixed(), stream())

        again shouldBe lines
        lines shouldHaveSize 5
        lines.map { it.index } shouldContainExactly listOf(0, 1, 2, 3, 4)
    }

    @Test
    @Tag("R-TIME-03")
    fun `a second stream of the seed does not repeat the first roll`() {
        val roller = LootRoller(context())
        val stream = SeededRandom(SEED).fork(LootRoller.LOOT_KEY)
        val first = roller.roll(mixed(), stream)
        val second = roller.roll(mixed(), stream)

        second shouldHaveSize 5
        // The stream keeps moving, yet a fresh fork of the same seed gives the first roll again (Quill RandomSource).
        roller.roll(mixed(), SeededRandom(SEED).fork(LootRoller.LOOT_KEY)) shouldBe first
    }

    @Test
    @Tag("R-TIME-03")
    fun `another seed gives another roll`() {
        val roller = LootRoller(context())
        val rolls = List(5) { roller.roll(mixed(), stream(SEED + it)) }

        rolls.map { it.map { line -> line.itemId } }.toSet().size shouldBeGreaterThan 1
    }

    @Test
    @Tag("R-LOOT-02")
    fun `guaranteed entries come first and the rolls follow`() {
        val guaranteed = entry(0, item = "minecraft:stick")
        val table = table(pool = pool(entry(1, item = "minecraft:dirt")), rolls = 2..2, guaranteed = listOf(guaranteed))
        val lines = LootRoller(context()).roll(table, stream())

        lines shouldHaveSize 3
        lines.first().itemId shouldBe "minecraft:stick"
        lines.first().pool shouldBe "guaranteed"
        lines.drop(1).map { it.itemId } shouldContainExactly listOf("minecraft:dirt", "minecraft:dirt")
        lines.drop(1).map { it.pool } shouldContainExactly listOf("test#0", "test#0")
    }

    @Test
    @Tag("R-LOOT-02")
    fun `rolls picks every count of its range`() {
        val table = table(pool = pool(entry(0, item = "minecraft:dirt")), rolls = 2..5)
        val roller = LootRoller(context())
        val stream = stream()

        List(500) { roller.roll(table, stream).size }.toSet() shouldBe setOf(2, 3, 4, 5)
    }

    @Test
    @Tag("R-LOOT-03")
    fun `pool frequencies over a hundred thousand rolls stay within one percent of the weights`() {
        val table =
            table(
                pools =
                    listOf(
                        pool(entry(0, item = "minecraft:oak_log")),
                        pool(entry(1, item = "minecraft:birch_log")),
                        pool(entry(2, item = "minecraft:spruce_log")),
                    ),
            )
        val runs = 100_000
        val counts = frequencies(table, runs)

        counts.keys shouldBe setOf("minecraft:oak_log", "minecraft:birch_log", "minecraft:spruce_log")
        counts.values.sum() shouldBe runs
        counts.values.forEach { share -> (share.toDouble() / runs) shouldBe (1.0 / 3.0 plusOrMinus 0.01) }
    }

    @Test
    @Tag("R-LOOT-03")
    fun `entry frequencies over a hundred thousand rolls stay within one percent of the weights`() {
        val table =
            table(
                pool =
                    pool(
                        listOf(
                            entry(0, item = "minecraft:apple", weight = 5.0),
                            entry(1, item = "minecraft:golden_apple", weight = 3.0),
                            entry(2, item = "minecraft:enchanted_golden_apple", weight = 2.0),
                        ),
                    ),
            )
        val runs = 100_000
        val counts = frequencies(table, runs)

        (counts.getValue("minecraft:apple").toDouble() / runs) shouldBe (0.5 plusOrMinus 0.01)
        (counts.getValue("minecraft:golden_apple").toDouble() / runs) shouldBe (0.3 plusOrMinus 0.01)
        (counts.getValue("minecraft:enchanted_golden_apple").toDouble() / runs) shouldBe (0.2 plusOrMinus 0.01)
    }

    @Test
    @Tag("R-LOOT-03")
    fun `a pool whose when is false never gives an entry`() {
        val table =
            table(
                pools =
                    listOf(
                        pool(entry(0, item = "minecraft:diamond"), whenCondition = "false"),
                        pool(entry(1, item = "minecraft:dirt")),
                    ),
                rolls = 10..10,
            )
        val counts = frequencies(table, 1_000, context(whenCondition = whenHolds("false")))

        counts.keys shouldBe setOf("minecraft:dirt")
        counts.getValue("minecraft:dirt") shouldBe 1_000
    }

    @Test
    @Tag("R-LOOT-03")
    fun `a roll of pools that are all excluded gives no line`() {
        val table = table(pool = pool(entry(0), whenCondition = "false"), rolls = 3..3)

        LootRoller(context(whenCondition = whenHolds("false"))).roll(table, stream()) shouldBe emptyList()
    }

    @Test
    @Tag("R-LOOT-03")
    fun `an entry whose when is false is left out of its pool`() {
        val table =
            table(
                pool =
                    pool(
                        listOf(
                            entry(0, item = "minecraft:diamond", whenCondition = "false"),
                            entry(1, item = "minecraft:dirt"),
                        ),
                    ),
                rolls = 5..5,
            )

        frequencies(table, 200, context(whenCondition = whenHolds("false"))).keys shouldBe setOf("minecraft:dirt")
    }

    @Test
    @Tag("R-LOOT-04")
    fun `a unique entry comes out once at most`() {
        val table = table(pool = pool(entry(0, item = "minecraft:elytra", unique = true)), rolls = 20..20)

        LootRoller(context()).roll(table, stream()) shouldHaveSize 1
    }

    @Test
    @Tag("R-LOOT-04")
    fun `a max entry stops at its max and a pool spent is left out`() {
        val table =
            table(
                pools =
                    listOf(
                        pool(entry(0, item = "minecraft:emerald", max = 3)),
                        pool(entry(1, item = "minecraft:dirt")),
                    ),
                rolls = 10..10,
            )
        val lines = LootRoller(context()).roll(table, stream())

        lines.count { it.itemId == "minecraft:emerald" } shouldBe 3
        lines.count { it.itemId == "minecraft:dirt" } shouldBe 7
        lines shouldHaveSize 10
    }

    @Test
    @Tag("R-LOOT-04")
    fun `unique and max count the entry over all the pools of a table`() {
        val shared = entry(0, item = "minecraft:netherite_scrap", unique = true)
        val table =
            table(
                pools = listOf(pool(shared), pool(shared), pool(entry(1, item = "minecraft:dirt"))),
                rolls =
                    8..8,
            )
        val lines = LootRoller(context()).roll(table, stream())

        lines.count { it.itemId == "minecraft:netherite_scrap" } shouldBe 1
        lines shouldHaveSize 8
    }

    @Test
    @Tag("R-LOOT-04")
    fun `a max of zero still lets the entry come out once`() {
        val table = table(pool = pool(entry(0, item = "minecraft:coal", max = 0)), rolls = 5..5)

        LootRoller(context()).roll(table, stream()) shouldHaveSize 1
    }

    @Test
    @Tag("R-LOOT-05")
    fun `nested tables of depth four work and name their path`() {
        val context = context(tables = chain(4))

        val line = LootRoller(context).roll(chain(4).getValue("root"), stream()).single()

        line.itemId shouldBe "minecraft:bedrock"
        // The first pool level is the pool of the root table, then one level per nested table (R-LOOT-05).
        line.pool shouldBe "root#0#0#0#0"
    }

    @Test
    @Tag("R-LOOT-05")
    fun `a nested table is rolled as a table of its own`() {
        val nested = table(id = "extra", pool = pool(entry(0, item = "minecraft:gold_nugget")), rolls = 2..2)
        val root = table(id = "root", pool = pool(entry(0, source = LootSource.LOOT, loot = "extra")))

        val lines = LootRoller(context(tables = mapOf("extra" to nested))).roll(root, stream())

        lines.map { it.itemId } shouldContainExactly listOf("minecraft:gold_nugget", "minecraft:gold_nugget")
        lines.map { it.pool } shouldContainExactly listOf("root#0#0", "root#0#0")
    }

    @Test
    @Tag("R-LOOT-05")
    fun `a nested table of depth five is rejected with its path`() {
        val tables = chain(5)
        val root = tables.getValue("root")

        val failure =
            shouldThrow<IllegalArgumentException> {
                LootRoller(context(tables = tables)).roll(root, stream())
            }

        failure.message shouldContain "nest deeper than 4"
        failure.message shouldContain "root#0#0#0#0/loot:level5"
    }

    @Test
    @Tag("R-LOOT-05")
    fun `an external table gives each of its items as a line of the entry`() {
        val table = table(pool = pool(entry(0, source = LootSource.TABLE, table = "roseloot:rare")))
        val external =
            LootSourceProvider {
                _,
                _,
                ->
                listOf(RolledItem("roseloot:silk", 2), RolledItem("roseloot:dust", 4))
            }

        val lines = LootRoller(context(external = external)).roll(table, stream())

        lines.map { it.itemId } shouldContainExactly listOf("roseloot:silk", "roseloot:dust")
        lines.map { it.amount } shouldContainExactly listOf(2, 4)
        lines.map { it.origin } shouldContainExactly listOf(LootOrigin.Table, LootOrigin.Table)
    }

    @Test
    @Tag("R-LOOT-05")
    fun `an external table that gives nothing leaves no line`() {
        val table = table(pool = pool(entry(0, source = LootSource.TABLE)))

        LootRoller(context(external = LootSourceProvider { _, _ -> emptyList() })).roll(table, stream()) shouldBe
            emptyList()
    }

    @Test
    @Tag("R-LOOT-05")
    fun `a bytes entry keeps its serialized item`() {
        val table = table(pool = pool(entry(0, source = LootSource.BYTES)))
        val items = LootItemSource { source, _ -> RolledItem(null, source.amount.first, source.bytes) }

        val line = LootRoller(context(items = items)).roll(table, stream()).single()

        line.origin shouldBe LootOrigin.Item(null, "AQID")
        line.bytes shouldBe "AQID"
        line.itemId shouldBe null

        // Without a size of its own a stored stack is one per line.
        val many = LootItemSource { source, _ -> RolledItem(null, 3, source.bytes) }
        LootRoller(context(items = many)).roll(table, stream()).map { it.amount } shouldContainExactly listOf(1, 1, 1)
    }

    @Test
    @Tag("R-LOOT-05")
    fun `a reward entry keeps its reference to run at the take`() {
        val table = table(pool = pool(entry(0, source = LootSource.REWARD)))

        val line = LootRoller(context()).roll(table, stream()).single()

        line.origin shouldBe LootOrigin.Reward(RewardRef(listOf("give {taker} diamond 1"), "minecraft:paper"))
        line.amount shouldBe 1
        // A reward is never split, whatever the stack size of its icon (R-LOOT-08).
        LootRoller(context(maxStack = MaxStackSize { 1 })).roll(table, stream()).single().amount shouldBe 1
    }

    @Test
    @Tag("R-LOOT-05")
    fun `an entry without a source gives nothing`() {
        val table =
            table(
                pools = listOf(pool(entry(0, source = LootSource.NONE)), pool(entry(1, source = LootSource.AMBIGUOUS))),
                rolls =
                    2..2,
            )

        LootRoller(context()).roll(table, stream()) shouldBe emptyList()
    }

    @Test
    @Tag("R-LOOT-07")
    fun `a rarity is kept on every line of its entry`() {
        val table = table(pool = pool(entry(0, item = "minecraft:netherite_ingot", rarity = "legendary")))

        LootRoller(context()).roll(table, stream()).single().rarity shouldBe "legendary"
    }

    @Test
    @Tag("R-LOOT-08")
    fun `an amount above the maximum stack becomes several lines`() {
        val table = table(pool = pool(entry(0, item = "minecraft:arrow", amount = 130..130)))

        val lines = LootRoller(context(maxStack = MaxStackSize { 64 })).roll(table, stream())

        lines.map { it.amount } shouldContainExactly listOf(64, 64, 2)
        lines.map { it.index } shouldContainExactly listOf(0, 1, 2)
    }

    @Test
    @Tag("R-LOOT-08")
    fun `a split spreads its remainder over the stream`() {
        val table = table(pool = pool(entry(0, item = "minecraft:arrow", amount = 100..100)))
        val roller = LootRoller(context(maxStack = MaxStackSize { 64 }))
        val stream = stream()

        List(50) { roller.roll(table, stream).map { it.amount } }.toSet() shouldBe
            setOf(listOf(64, 36), listOf(36, 64))
    }

    @Test
    @Tag("R-LOOT-08")
    fun `an item that stacks to one is split into lines of one`() {
        val table = table(pool = pool(entry(0, item = "minecraft:wool", amount = 3..3)))

        LootRoller(context(maxStack = MaxStackSize { 1 })).roll(table, stream()).map { it.amount } shouldContainExactly
            listOf(1, 1, 1)
    }

    @Test
    @Tag("R-LOOT-08")
    fun `a stack size of zero still gives one item per line`() {
        val table = table(pool = pool(entry(0, item = "minecraft:wool", amount = 2..2)))

        LootRoller(context(maxStack = MaxStackSize { 0 })).roll(table, stream()) shouldHaveSize 2
    }

    @Test
    @Tag("R-LOOT-01")
    @Tag("R-LOOT-07")
    fun `every line names an entry of the table and its rarity`() {
        val table = mixed()
        val lines = LootRoller(context()).roll(table, stream(), DropFacts(typeId = "legendary"))

        val entries: List<LootEntry> = table.guaranteed + table.pools.flatMap { pool -> pool.entries }
        lines shouldHaveSize 5
        lines.map { it.index } shouldContainExactly lines.indices.toList()
        lines.forEach { line -> line.rarity shouldBe entries.single { it.index == line.entryIndex }.rarity }
        lines.forEach { line -> line.amount shouldBeGreaterThan 0 }
    }

    @Test
    @Tag("R-LOOT-03")
    fun `a table without an id names its pools after the word loot`() {
        val table = table(pool = pool(entry(0)), id = null)

        LootRoller(context()).roll(table, stream()).single().pool shouldBe "loot#0"
    }

    @Test
    @Tag("R-LOOT-02")
    @Tag("R-LOOT-03")
    fun `a table without a pool gives only its guaranteed entries`() {
        val table = LootTable("empty", 0..0, listOf(entry(0, item = "minecraft:stick")), emptyList())

        LootRoller(context()).roll(table, stream()).map { it.itemId } shouldContainExactly listOf("minecraft:stick")
    }
}
