// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import io.kotest.matchers.collections.shouldBeEmpty
import org.bukkit.Location
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.Test

class LootProviderTest {
    @Test
    fun `a provider that ignores places rolls the same table anywhere`() {
        val provider =
            object : LootProvider {
                override fun roll(table: String) = emptyList<ItemStack>()
            }

        provider.roll("rare", Location(null, 0.0, 0.0, 0.0)).shouldBeEmpty()
    }
}
