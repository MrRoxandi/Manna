// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import org.bukkit.entity.Player

/**
 * Publishes Manna placeholders to a placeholder plugin (DSL section 15, R-BRG-03).
 *
 * The provider is asked for the value of one placeholder name at a time, so a bridge only maps the
 * names it advertises.
 */
public interface PlaceholderExporter {
    /**
     * Resolves a Manna placeholder.
     *
     * @param name the placeholder name without a plugin prefix, for example `drop_count`.
     * @param player the player the placeholder is resolved for, or null for a player-less context.
     * @return the value, or null when this provider does not know [name].
     */
    public fun resolve(
        name: String,
        player: Player?,
    ): String?
}
