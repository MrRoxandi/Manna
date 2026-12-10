package dev.roxandi.manna.api.provider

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
}
