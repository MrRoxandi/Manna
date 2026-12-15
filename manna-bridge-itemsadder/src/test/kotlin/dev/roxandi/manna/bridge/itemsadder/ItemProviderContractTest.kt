// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.itemsadder

import dev.lone.itemsadder.api.CustomStack
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.registry.ItemProviders
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.verify
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.Test

class ItemProviderContractTest {
    @Test
    fun `a namespaced item round trips and unknown items return null`() {
        val ruby = mockk<ItemStack>(relaxUnitFun = true)
        every { ruby.maxStackSize } returns 64
        val custom = mockk<CustomStack>()
        every { custom.itemStack } returns ruby
        every { custom.namespacedID } returns "market:ruby"
        val other = mockk<ItemStack>()
        mockkStatic(CustomStack::class) {
            every { CustomStack.getInstance("market:ruby") } returns custom
            every { CustomStack.getInstance("market:unknown") } returns null
            every { CustomStack.byItemStack(ruby) } returns custom
            every { CustomStack.byItemStack(other) } returns null

            val service = mockk<MannaService>()
            every { service.itemProviders } returns ItemProviders()
            ItemsAdderBridge(service).enable()
            val provider = checkNotNull(service.itemProviders["itemsadder"])
            provider.create("itemsadder:market:ruby", 3) shouldBe ruby
            verify { ruby.amount = 3 }
            provider.identify(ruby) shouldBe "itemsadder:market:ruby"
            provider.create("itemsadder:market:unknown", 1) shouldBe null
            provider.identify(other) shouldBe null
        }
    }
}
