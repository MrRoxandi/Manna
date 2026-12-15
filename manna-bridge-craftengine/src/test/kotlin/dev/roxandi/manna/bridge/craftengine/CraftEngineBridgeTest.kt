// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.craftengine

import dev.roxandi.manna.api.MannaService
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-BRG-01")
class CraftEngineBridgeTest {
    private val api = mockk<CraftEngineApi>(relaxed = true)

    @Test
    fun `an item id loses its prefix for CraftEngine and gets it back when recognised`() {
        val stack = mockk<ItemStack>(relaxed = true)
        every { stack.maxStackSize } returns 16
        every { api.build("ns:ruby") } returns stack
        every { api.build("ns:nothing") } returns null
        every { api.identify(any()) } returns null
        every { api.identify(stack) } returns "ns:ruby"
        val items = CraftEngineItemProvider(api)

        items.create("craftengine:ns:ruby", 40) shouldBe stack
        verify { stack.amount = 16 }
        items.create("craftengine:ns:nothing", 1).shouldBeNull()
        items.identify(stack) shouldBe "craftengine:ns:ruby"
        items.identify(mockk()).shouldBeNull()
    }

    @Test
    @Tag("R-CAR-04")
    fun `the crate places and removes only its own furniture`() {
        val at = mockk<Location>()
        every { api.place(at, "ns:crate", FurnitureContainer.MARK) } returns true
        every { api.remove(at, FurnitureContainer.MARK) } returns true
        val crate = FurnitureContainer(api)

        crate.place(at, "craftengine:ns:crate", 3, "title") shouldBe true
        crate.place(at, 3, "title") shouldBe false
        crate.remove(at) shouldBe true
    }

    @Test
    fun `a click on a marked crate reaches the listener and a click on other furniture does not`() {
        val at = mockk<Location>()
        val alex = mockk<Player>()
        val event =
            mockk<FurnitureInteractEvent>(relaxed = true) {
                every { location() } returns at
                every { player() } returns alex
            }
        val clicks = mutableListOf<Pair<Location, Player>>()
        val crate = FurnitureContainer(api)
        crate.onInteract(event)
        crate.onClick { location, player -> clicks += location to player }

        every { api.marked(event, FurnitureContainer.MARK) } returns false
        crate.onInteract(event)
        clicks shouldBe emptyList()
        every { api.marked(event, FurnitureContainer.MARK) } returns true
        crate.onInteract(event)

        clicks shouldBe listOf(at to alex)
        verify { event.isCancelled = true }
    }

    @Test
    fun `enable registers the items, the container and the listener`() {
        val service = mockk<MannaService>(relaxed = true)
        val plugin = mockk<Plugin>(relaxed = true)

        CraftEngineBridge(plugin, service).enable()

        verify { service.itemProviders.register("craftengine", any()) }
        verify { service.containers.register("furniture", any()) }
    }
}
