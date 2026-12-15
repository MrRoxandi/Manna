// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import org.bukkit.Location
import org.bukkit.inventory.ItemStack

/**
 * Feeds external loot tables into a roll, for example `table: roseloot:id` (R-LOOT-05).
 *
 * A table may produce zero or more items, so a bridge never has to invent an empty entry.
 */
public interface LootProvider {
    /**
     * Rolls one external table.
     *
     * @param table the table id without the provider prefix.
     * @return the rolled stacks, possibly empty.
     */
    public fun roll(table: String): List<ItemStack>

    /** Rolls [table] for a drop at [location], which a table may use as its origin; null for a roll without a drop. */
    public fun roll(
        table: String,
        location: Location?,
    ): List<ItemStack> = roll(table)
}
