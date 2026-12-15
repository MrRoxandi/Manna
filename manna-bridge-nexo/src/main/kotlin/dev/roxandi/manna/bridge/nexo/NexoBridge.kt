// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.nexo

import com.nexomc.nexo.api.NexoItems
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.ItemProvider
import org.bukkit.inventory.ItemStack

/** Resolves `nexo:<id>` through the installed Nexo plugin. */
public class NexoBridge(
    private val service: MannaService,
) {
    /** Registers the item provider. */
    public fun enable() {
        service.itemProviders.register("nexo", NexoItemsProvider())
    }
}

internal class NexoItemsProvider(
    private val build: (String) -> ItemStack? = { NexoItems.itemFromId(it)?.build() },
    private val lookup: (ItemStack) -> String? = { NexoItems.idFromItem(it) },
) : ItemProvider {
    override fun create(
        item: String,
        amount: Int,
    ): ItemStack? = build(item.removePrefix("nexo:"))?.also { it.amount = amount.coerceIn(1, it.maxStackSize) }

    override fun identify(stack: ItemStack): String? = lookup(stack)?.let { "nexo:$it" }
}
