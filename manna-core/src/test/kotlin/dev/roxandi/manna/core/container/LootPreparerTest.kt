// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.container

import dev.roxandi.manna.api.provider.LootProvider
import dev.roxandi.manna.api.registry.LootProviders
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.domain.LootSource
import dev.roxandi.manna.engine.domain.RevealMode
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import java.util.Base64

class LootPreparerTest {
    private val snapshot = EXAMPLES_COMPILED.snapshot!!
    private val preparer = LootPreparer(snapshot.loot)

    @BeforeEach
    fun setUp() {
        MockBukkit.mock()
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    @Test
    @Tag("R-LOOT-01")
    @Tag("R-TIME-03")
    fun `one seed rolls one loot and one plan`() {
        val type = snapshot.drops.getValue("legendary")
        val seeds = (1L..40L).map { preparer.roll(type, it) }

        seeds.forEachIndexed { seed, items ->
            preparer.roll(type, seed + 1L) shouldBe items
            items.first().itemId shouldBe "minecraft:enchanted_golden_apple"
            items.map { it.index } shouldBe items.indices.toList()
            items.forEach { it.amount shouldBeInRange 1..64 }
        }
        seeds.distinct().size shouldNotBe 1
        val items = seeds.first()
        preparer.plan(type, 1, items) shouldBe preparer.plan(type, 1, items)
    }

    @Test
    @Tag("R-REV-01")
    fun `the plan places every item once in the container`() {
        val type = snapshot.drops.getValue("common")
        val items = preparer.roll(type, 7)
        val plan = preparer.plan(type, 7, items)

        plan.steps.map { it.itemIndex }.sorted() shouldBe items.map { it.index }
        plan.steps
            .map { it.slot }
            .distinct()
            .size shouldBe items.size
        plan.steps.forEach { it.slot shouldBeInRange 0..26 }
        plan.steps.zipWithNext().forEach { (a, b) -> (a.at <= b.at) shouldBe true }
    }

    @Test
    @Tag("R-LOOT-03")
    fun `a pool with a when stays out until the conditions run on the server`() {
        val type = snapshot.drops.getValue("legendary")
        (1L..200L).flatMap { preparer.roll(type, it) }.forEach {
            it.itemId shouldNotBe "minecraft:elytra"
            it.reward shouldBe null
        }
    }

    @Test
    @Tag("R-LOOT-06")
    fun `a reward entry keeps its actions and icon`() {
        val legendary = snapshot.drops.getValue("legendary")
        val pool = legendary.loot.pools[2]
        val rewardOnly =
            legendary.copy(
                loot =
                    legendary.loot.copy(
                        rolls = 1..1,
                        guaranteed = emptyList(),
                        pools = listOf(pool.copy(whenCondition = null, entries = listOf(pool.entries[1]))),
                    ),
            )
        val item = preparer.roll(rewardOnly, 3).single()
        item.reward shouldBe pool.entries[1].reward
        item.icon shouldBe "minecraft:gold_ingot"
        item.label shouldBe "<yellow>500 coins"
    }

    @Test
    @Tag("R-LOOT-05")
    fun `an external table is rolled by its provider at the drop and a missing provider is warned once`() {
        val warnings = mutableListOf<String>()
        val places = mutableListOf<Location?>()
        val providers = LootProviders()
        providers.register(
            "roseloot",
            object : LootProvider {
                override fun roll(table: String) = listOf(ItemStack(Material.BREAD, 3))

                override fun roll(
                    table: String,
                    location: Location?,
                ): List<ItemStack> {
                    places += location
                    return roll(table)
                }
            },
        )
        val at = Location(null, 1.0, 2.0, 3.0)
        val common = snapshot.drops.getValue("common")
        val pool = common.loot.pools.first()

        fun table(id: String) =
            common.copy(
                loot =
                    common.loot.copy(
                        rolls = 1..1,
                        guaranteed = emptyList(),
                        pools =
                            listOf(
                                pool.copy(
                                    whenCondition = null,
                                    entries = listOf(pool.entries.first().copy(source = LootSource.TABLE, table = id)),
                                ),
                            ),
                    ),
            )
        val preparer = LootPreparer(snapshot.loot, providers = providers, locate = { at }, warn = warnings::add)

        val item = preparer.roll(table("roseloot:rare"), 1, DropPoint("world", 1.0, 2.0, 3.0)).single()
        // Three loaves are one stack, not one slot each (R-LOOT-08).
        item.amount shouldBe 3
        ItemStack.deserializeBytes(Base64.getDecoder().decode(item.bytes)).type shouldBe Material.BREAD
        places shouldBe listOf<Location?>(at)

        preparer.roll(table("nothing:rare"), 1).shouldBeEmpty()
        preparer.roll(table("nothing:rare"), 2).shouldBeEmpty()
        warnings.size shouldBe 1
    }

    @Test
    @Tag("R-REV-09")
    fun `an instant plan reveals everything at once`() {
        val common = snapshot.drops.getValue("common")
        val instant = common.copy(reveal = common.reveal.copy(mode = RevealMode.INSTANT))
        val items = preparer.roll(instant, 5)
        preparer
            .plan(instant, 5, items)
            .steps
            .map { it.at }
            .distinct() shouldBe listOf(0L)
    }
}
