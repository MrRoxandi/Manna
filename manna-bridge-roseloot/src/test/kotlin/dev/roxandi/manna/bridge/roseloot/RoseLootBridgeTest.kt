// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.roseloot

import dev.rosewood.roseloot.api.RoseLootAPI
import dev.rosewood.roseloot.loot.LootResult
import dev.rosewood.roseloot.loot.LootTable
import dev.rosewood.roseloot.loot.context.LootContext
import dev.roxandi.manna.api.MannaService
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.bukkit.Location
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-LOOT-05")
class RoseLootBridgeTest {
    private val api = mockk<RoseLootAPI>()
    private val table = mockk<LootTable>()
    private val context = mockk<LootContext>()
    private val places = mutableListOf<Location>()
    private val builder = mockk<LootContext.Builder> { every { build() } returns context }
    private val tables = RoseLootTables({ api }, { builder }) { _, at -> places += at }

    @Test
    fun `a table is rolled at the place of the drop and empty stacks are left out`() {
        val bread = mockk<ItemStack> { every { isEmpty } returns false }
        val air = mockk<ItemStack> { every { isEmpty } returns true }
        val result = mockk<LootResult> { every { lootContents.items } returns listOf(bread, air) }
        every { api.getLootTable("rare") } returns table
        every { api.getLoot(table, context) } returns result

        val at = Location(null, 1.0, 2.0, 3.0)
        tables.roll("rare", at) shouldBe listOf(bread)
        tables.roll("rare") shouldBe listOf(bread)
        places shouldBe listOf(at)
    }

    @Test
    fun `a table that is not loaded gives nothing`() {
        every { api.getLootTable("nothing") } returns null

        tables.roll("nothing").shouldBeEmpty()
    }

    @Test
    @Tag("R-BRG-01")
    fun `enable registers the provider under roseloot`() {
        val service = mockk<MannaService>(relaxed = true)

        RoseLootBridge(service).enable()

        verify { service.lootProviders.register("roseloot", any()) }
    }
}
