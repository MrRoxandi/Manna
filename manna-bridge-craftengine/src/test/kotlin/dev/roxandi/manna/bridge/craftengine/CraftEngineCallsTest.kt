// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.craftengine

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture
import net.momirealms.craftengine.bukkit.api.CraftEngineItems
import net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture
import net.momirealms.craftengine.bukkit.item.BukkitItemDefinition
import net.momirealms.craftengine.core.util.Key
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.entity.Entity
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataContainer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-BRG-01")
class CraftEngineCallsTest {
    private val calls = CraftEngineCalls()
    private val mark = FurnitureContainer.MARK
    private val data = mockk<PersistentDataContainer>(relaxed = true)
    private val entity = mockk<Entity> { every { persistentDataContainer } returns data }
    private val furniture = mockk<BukkitFurniture> { every { bukkitEntity() } returns entity }
    private val world = mockk<World>()
    private val at = mockk<Location> { every { this@mockk.world } returns this@CraftEngineCallsTest.world }

    @BeforeEach
    fun setUp() {
        mockkStatic(CraftEngineItems::class, CraftEngineFurniture::class)
    }

    @AfterEach
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `items are built and recognised by their keys`() {
        val stack = mockk<ItemStack>()
        val definition = mockk<BukkitItemDefinition> { every { buildBukkitItem() } returns stack }
        every { CraftEngineItems.byId("ns:ruby") } returns definition
        every { CraftEngineItems.byId("ns:none") } returns null
        every { CraftEngineItems.getCustomItemId(stack) } returns Key.of("ns", "ruby")

        calls.build("ns:ruby") shouldBe stack
        calls.build("ns:none").shouldBeNull()
        calls.identify(stack) shouldBe "ns:ruby"
    }

    @Test
    fun `placed furniture is marked and only marked furniture is removed or answered`() {
        every { CraftEngineFurniture.place(at, Key.of("ns:crate")) } returns furniture
        every { CraftEngineFurniture.place(at, Key.of("ns:none")) } returns null
        calls.place(at, "ns:crate", mark) shouldBe true
        calls.place(at, "ns:none", mark) shouldBe false
        verify { data.set(mark, any<org.bukkit.persistence.PersistentDataType<Byte, Boolean>>(), true) }

        every { world.getNearbyEntities(at, any(), any(), any()) } returns listOf(entity)
        every { data.has(mark) } returns true
        every { CraftEngineFurniture.remove(entity) } returns true
        calls.remove(at, mark) shouldBe true
        every { data.has(mark) } returns false
        calls.remove(at, mark) shouldBe false

        val event = mockk<FurnitureInteractEvent> { every { furniture() } returns this@CraftEngineCallsTest.furniture }
        calls.marked(event, mark) shouldBe false
    }
}
