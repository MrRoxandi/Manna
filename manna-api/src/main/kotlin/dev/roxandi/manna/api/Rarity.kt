// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api

/**
 * Loot rarity (R-LOOT-07). The declaration order is the ascending rarity order used by reveal plans
 * and by `announce_rarities`.
 *
 * [key] is the text used by configs, storage and `{item.rarity}` placeholders.
 */
public enum class Rarity(
    public val key: String,
) {
    /** The default rarity of a loot entry. */
    COMMON("common"),

    /** One step above [COMMON]. */
    UNCOMMON("uncommon"),

    /** Announced by default (`announce_rarities`). */
    RARE("rare"),

    /** Announced by default (`announce_rarities`). */
    EPIC("epic"),

    /** Announced by default (`announce_rarities`); the rarest tier. */
    LEGENDARY("legendary"),
}
