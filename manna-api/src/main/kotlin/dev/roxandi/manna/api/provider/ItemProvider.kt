// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import org.bukkit.inventory.ItemStack

/**
 * Turns config item ids into items and recognises them again (ARCHITECTURE section 10).
 *
 * The core registers the vanilla provider; bridges register their own, so `craftengine:ruby` and
 * `minecraft:diamond` resolve through the provider whose id prefixes the item id.
 */
public interface ItemProvider {
    /**
     * Creates the item behind [item].
     *
     * @param item the item id as written in configs.
     * @param amount the stack size, at least 1.
     * @return the stack, or null when this provider does not know [item].
     */
    public fun create(
        item: String,
        amount: Int,
    ): ItemStack?

    /**
     * Recognises an item this provider produced.
     *
     * @return the config item id of [stack], or null when it is not from this provider.
     */
    public fun identify(stack: ItemStack): String?
}
