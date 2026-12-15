// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.itemsadder

import dev.lone.itemsadder.api.CustomStack
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.ItemProvider
import org.bukkit.inventory.ItemStack

/** Resolves `itemsadder:<namespace>:<id>` through the installed ItemsAdder plugin. */
public class ItemsAdderBridge(
    private val service: MannaService,
) {
    /** Registers the item provider. */
    public fun enable() {
        service.itemProviders.register("itemsadder", ItemsAdderProvider())
    }
}

internal class ItemsAdderProvider : ItemProvider {
    override fun create(
        item: String,
        amount: Int,
    ): ItemStack? =
        CustomStack.getInstance(item.removePrefix("itemsadder:"))?.itemStack?.also {
            it.amount = amount.coerceIn(1, it.maxStackSize)
        }

    override fun identify(stack: ItemStack): String? =
        CustomStack.byItemStack(stack)?.let { "itemsadder:${it.namespacedID}" }
}
