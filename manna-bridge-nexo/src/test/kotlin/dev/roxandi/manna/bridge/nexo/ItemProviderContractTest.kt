// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.nexo

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.registry.ItemProviders
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.Test

class ItemProviderContractTest {
    @Test
    fun `the bridge registers the nexo namespace`() {
        val service = mockk<MannaService>()
        every { service.itemProviders } returns ItemProviders()
        NexoBridge(service).enable()
        (service.itemProviders["nexo"] is NexoItemsProvider) shouldBe true
    }

    @Test
    fun `a known item round trips and unknown items return null`() {
        val ruby = mockk<ItemStack>(relaxUnitFun = true)
        every { ruby.maxStackSize } returns 16
        val provider =
            NexoItemsProvider(
                { id -> ruby.takeIf { id == "ruby" } },
                { stack -> "ruby".takeIf { stack === ruby } },
            )

        provider.create("nexo:ruby", 32) shouldBe ruby
        verify { ruby.amount = 16 }
        provider.identify(ruby) shouldBe "nexo:ruby"
        provider.create("nexo:unknown", 1) shouldBe null
        provider.identify(mockk()) shouldBe null
    }
}
