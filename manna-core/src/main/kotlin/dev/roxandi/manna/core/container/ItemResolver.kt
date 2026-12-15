// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.container

import dev.roxandi.manna.api.registry.ItemProviders
import org.bukkit.Material
import org.bukkit.inventory.ItemStack

/**
 * The item behind a config id (ARCHITECTURE section 10): the provider whose id prefixes it, such as
 * `craftengine:ns:id`, else the vanilla material. An id that nobody knows is `MN-LOOT-003`, warned once.
 */
internal class ItemResolver(
    private val providers: ItemProviders = ItemProviders(),
    private val warn: (String) -> Unit = {},
) {
    private val missing = HashSet<String>()

    fun create(
        id: String,
        amount: Int = 1,
    ): ItemStack? {
        val provider = providers[id.substringBefore(':', "minecraft")]
        val stack =
            if (provider != null) {
                provider.create(id, amount)
            } else {
                Material.matchMaterial(id)?.takeIf { it.isItem }?.let { ItemStack(it, amount) }
            }
        if (stack == null && missing.add(id)) warn("MN-LOOT-003: the item $id is not known")
        return stack
    }

    fun maxStack(id: String): Int = create(id)?.maxStackSize ?: 1
}
