// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.roseloot

import dev.rosewood.roseloot.api.RoseLootAPI
import dev.rosewood.roseloot.loot.context.LootContext
import dev.rosewood.roseloot.loot.context.LootContextParams
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.LootProvider
import org.bukkit.Location
import org.bukkit.inventory.ItemStack

/** The bridge to RoseLoot: `table: roseloot:id` in a loot table rolls that table of RoseLoot (R-LOOT-05). */
public class RoseLootBridge(
    private val service: MannaService,
) {
    /** Registers the loot provider. */
    public fun enable() {
        service.lootProviders.register("roseloot", RoseLootTables())
    }
}

/** The items of a RoseLoot table, rolled with the place of the drop as its origin; an unknown table gives nothing. */
internal class RoseLootTables(
    private val api: () -> RoseLootAPI = RoseLootAPI::getInstance,
    // Two seams: the parameters of a RoseLoot context can be touched only while its plugin runs.
    private val builder: () -> LootContext.Builder = { LootContext.builder() },
    private val origin: (LootContext.Builder, Location) -> Unit = { context, at ->
        context.put(LootContextParams.ORIGIN, at)
    },
) : LootProvider {
    override fun roll(table: String): List<ItemStack> = roll(table, null)

    override fun roll(
        table: String,
        location: Location?,
    ): List<ItemStack> {
        val rose = api()
        val found = rose.getLootTable(table) ?: return emptyList()
        val context = builder()
        location?.let { origin(context, it) }
        return rose
            .getLoot(found, context.build())
            .lootContents
            .items
            .filterNot { it.isEmpty }
    }
}
