// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

/**
 * Immutable details of a loot entry in a drop, in the engine's slot and index numbering.
 * [label] and [rarity] are the same values exposed as `item.name` and `item.rarity` in content.
 */
public data class DropLootSnapshot(
    public val index: Int,
    public val slot: Int,
    public val label: String,
    public val amount: Int,
    public val rarity: String,
)
