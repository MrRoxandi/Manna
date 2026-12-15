// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.loot

import dev.roxandi.manna.engine.domain.LootSource
import dev.roxandi.manna.engine.loot.LootFixtures.SEED
import dev.roxandi.manna.engine.loot.LootFixtures.context
import dev.roxandi.manna.engine.loot.LootFixtures.entry
import dev.roxandi.manna.engine.loot.LootFixtures.pool
import dev.roxandi.manna.engine.loot.LootFixtures.table
import dev.roxandi.quill.core.SeededRandom
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class LootSimulationTest {
    private val table =
        table(
            pools =
                listOf(
                    pool(
                        listOf(
                            entry(1, item = "minecraft:diamond", rarity = "rare"),
                            entry(2, item = "minecraft:dirt"),
                            entry(3, item = "minecraft:emerald", amount = 70..70, rarity = "epic"),
                        ),
                    ),
                ),
            rolls = 2..2,
            guaranteed = listOf(entry(0, item = "minecraft:stick", amount = 2..2)),
        )

    @Test
    @Tag("R-LOOT-09")
    fun `a simulation counts the roll of the game`() {
        val report = LootRoller(context()).simulate(table, 1_000, seed = SeededRandom(SEED))

        report.samples shouldBe 1_000
        // One guaranteed line and two choices; each emerald choice splits into stacks of 64 and 6 (R-LOOT-08).
        report.averageEntries shouldBe (3.0 + 2.0 / 3 plusOrMinus 0.05)
        report.averageItems shouldBe (2.0 + 2.0 * (1.0 + 1.0 + 70.0) / 3 plusOrMinus 2.0)
        report.entries.map { it.id } shouldContainExactly listOf("guaranteed#0", "entry#1", "entry#2", "entry#3")
        report.entries.first().ratio shouldBe 1.0
        report.entries.first().items shouldBe 2_000
        // Two choices per sample; an entry that comes out twice in one sample still counts once in its ratio.
        (report.entries.drop(1).sumOf { it.ratio } in 1.5..2.0) shouldBe true
        report.rarities.map { it.id } shouldContainExactly listOf("common", "epic", "rare")
        report.rarities.forEach { it.samples shouldBeGreaterThan 0 }
    }

    @Test
    @Tag("R-LOOT-09")
    fun `a simulation of the same seed is the same run`() {
        val roller = LootRoller(context())

        roller.simulate(table, 500, seed = SeededRandom(42)) shouldBe
            roller.simulate(table, 500, seed = SeededRandom(42))
    }

    @Test
    @Tag("R-LOOT-09")
    fun `a simulation stops at the largest run`() {
        val small = table(pool = pool(entry(0)))

        val report = LootRoller(context()).simulate(small, MAX_LOOT_SAMPLES + 1, seed = SeededRandom(1))

        report.samples shouldBe MAX_LOOT_SAMPLES
    }

    @Test
    @Tag("R-LOOT-09")
    fun `a table of an external source needs its provider, as a roll in the game does`() {
        val external = table(pool = pool(entry(0, source = LootSource.TABLE)))
        val context = context(external = { _, _ -> listOf(RolledItem("roseloot:item", 1)) })

        val report = LootRoller(context).simulate(external, 10, seed = SeededRandom(1))

        report.averageItems shouldBe 1.0
        report.entries.single().id shouldContain "entry#0"
    }

    @Test
    @Tag("R-LOOT-09")
    fun `a run of no samples is refused`() {
        val failure =
            shouldThrow<IllegalArgumentException> {
                LootRoller(context()).simulate(table, 0, seed = SeededRandom(1))
            }

        failure.message shouldContain "samples"
    }
}
