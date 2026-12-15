// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.placeholder

import org.bukkit.entity.Player

/**
 * The values Manna offers to placeholder plugins (DSL section 15), by key without the `manna_` prefix: `next_in`,
 * `next_type`, `active_count`, `active_<n>_<field>` (`name`, `x`, `z`, `area`, `phase`, `left`), `nearest_distance`,
 * `nearest_direction` and `player_looted_today`.
 */
public fun interface PlaceholderValues {
    /** The text of [key] for [player], or null when the key is not known or needs a player and has none. */
    public fun resolve(
        key: String,
        player: Player?,
    ): String?
}

/**
 * Evaluates the text of a placeholder plugin for the conditions `papi('%…%')` and `placeholder('<…>')` (R-BRG-03). A
 * bridge registers one for its plugin with `MannaService.registerPlaceholderQuery`.
 */
public interface PlaceholderQuery {
    /** The word of the condition this query answers: `papi` or `placeholder`. */
    public val word: String

    /** The text with every placeholder replaced; [player] is the player of the context, or null. */
    public fun query(
        text: String,
        player: Player?,
    ): String
}
