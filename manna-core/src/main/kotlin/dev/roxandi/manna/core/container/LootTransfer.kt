// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.container

import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.PlayerInventory

/** Runs without suspension on the inventory owner. A failed insertion can have filled some stacks. */
@Suppress("TooGenericExceptionCaught")
internal fun transferLoot(
    inventory: PlayerInventory,
    stack: ItemStack,
    overflow: (ItemStack) -> Unit,
    report: (RuntimeException) -> Unit,
): Boolean {
    fun count() = inventory.storageContents.sumOf { if (it != null && it.isSimilar(stack)) it.amount else 0 }

    val before = count()
    val leftovers =
        try {
            // Some inventory implementations mutate the argument to reflect what did not fit.
            inventory.addItem(stack.clone()).values
        } catch (failure: RuntimeException) {
            report(failure)
            val inserted = count() - before
            if (inserted in 1 until stack.amount) overflow(stack.clone().also { it.amount -= inserted })
            return inserted != 0
        }
    leftovers.forEach(overflow)
    return true
}
