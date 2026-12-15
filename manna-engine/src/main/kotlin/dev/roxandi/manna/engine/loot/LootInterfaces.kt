// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.loot

import dev.roxandi.manna.engine.domain.LootEntry
import dev.roxandi.manna.engine.domain.LootTable
import dev.roxandi.manna.engine.machine.DropFacts
import dev.roxandi.quill.core.RandomSource

/**
 * Tells whether the `when` of a pool or an entry holds at the moment of the roll (DSL section 4, R-LOOT-03). The
 * expressions are compiled by the content pipeline; the roller only asks. A condition that fails at evaluation is
 * `false` (Quill R-EXP-06), which excludes the pool or the entry.
 */
public fun interface LootWhen {
    /** The condition of [text] in the context of [facts]; a null [text] means no condition and is always true. */
    public fun test(
        text: String?,
        facts: DropFacts,
    ): Boolean
}

/** The interface through which an entry reaches its item (R-LOOT-05): vanilla, another provider or chest bytes. */
public fun interface LootItemSource {
    /** The item of an `item:` or `bytes:` entry, or fail with a message that names the entry. */
    public fun resolve(
        entry: LootEntry,
        rand: RandomSource,
    ): RolledItem
}

/**
 * The maximum stack of an item, by item id. A rolled amount above it is split into several entries (R-LOOT-08); an
 * item whose size is not known stacks to one.
 */
public fun interface MaxStackSize {
    public fun of(itemId: String): Int

    /** The maximum stack of a stored stack, such as a `bytes:` entry. */
    public fun ofBytes(bytes: String): Int = 1
}

/**
 * A reference to everything a reward entry needs to run its actions and to draw its icon (DSL section 4, R-LOOT-06):
 * the actions as written and the id of the icon item.
 */
public data class RewardRef(
    public val actions: List<String>,
    public val icon: String?,
)

/** The entries of a Manna table nested at a place of another table (R-LOOT-05). */
public fun interface NestedLootTables {
    /**
     * The table at [path], such as `legendary#2` for a pool of the table `legendary`; the content pipeline has already
     * rejected cycles (MN-REF-002).
     */
    public fun table(path: String): LootTable
}

/**
 * The external loot tables of the `table:` entries, provided by a bridge such as RoseLoot (R-LOOT-05). One call gives
 * the items of one entry, from none to any number; a table that is not loaded gives nothing.
 */
public fun interface LootSourceProvider {
    /** The id as written, such as `roseloot:rare`. */
    public fun roll(
        table: String,
        rand: RandomSource,
    ): List<RolledItem>
}

/**
 * Everything the roller reaches outside itself: the items, the conditions, the external tables, the nested Manna
 * tables, the maximum stack sizes and the rewards. A test supplies fakes; the runtime supplies the providers of the
 * server.
 */
public data class LootContext(
    public val whenCondition: LootWhen,
    public val items: LootItemSource,
    public val maxStack: MaxStackSize,
    public val nested: NestedLootTables,
    public val external: LootSourceProvider,
    /** Reward entries are kept as references to be run when the icon is taken (R-LOOT-06). */
    public val reward: (LootEntry) -> RewardRef,
) {
    public companion object {
        /** A context for a table without `when`, nested, external or reward sources; the item source must be given. */
        public fun of(
            items: LootItemSource,
            maxStack: MaxStackSize,
        ): LootContext =
            LootContext(
                whenCondition = { _, _ -> true },
                items = items,
                maxStack = maxStack,
                nested = { id -> throw IllegalArgumentException("no nested loot table $id is loaded") },
                external = { _, _ -> emptyList() },
                reward = { entry -> RewardRef(entry.reward, entry.icon?.format()) },
            )
    }
}

/** The source of one rolled entry: the data a later phase needs to place, show and take it. */
public sealed interface LootOrigin {
    /** An `item:` entry; [itemId] and [bytes] are the Base64 of a `bytes:` entry. */
    public data class Item(
        public val itemId: String?,
        public val bytes: String?,
    ) : LootOrigin

    /** A `table:` entry: the items of an external table. */
    public data object Table : LootOrigin

    /** A `loot:` entry: the entries of a nested Manna table. */
    public data object Loot : LootOrigin

    /** A `reward:` entry, kept as an icon until it is taken (R-LOOT-06). */
    public data class Reward(
        public val ref: RewardRef,
    ) : LootOrigin
}

/** One item a source gives; [itemId] is null for serialized bytes and for rewards. */
public data class RolledItem(
    public val itemId: String?,
    public val amount: Int,
    public val bytes: String? = null,
) {
    public companion object {
        /** A `reward:` entry when it is rolled; the amount has no meaning. */
        public val REWARD: RolledItem = RolledItem(null, 1)
    }
}

/** One entry of a rolled table, ready for the reveal plan (ARCHITECTURE section 5). */
public data class RolledEntry(
    /** The position in this roll, from zero, as the reveal plan and the container refer to it. */
    public val index: Int,
    /** The table entry this item came from: its `index`, its `when`, `unique` and `max` count per this index. */
    public val entryIndex: Int,
    /** The id of the pool, `guaranteed`, or the path of a nested one such as `legendary#2` or `legendary#2/extra#0`. */
    public val pool: String,
    public val origin: LootOrigin,
    public val itemId: String?,
    public val amount: Int,
    public val bytes: String?,
    public val rarity: String,
    /** The `name`, `lore` and `enchant` of the entry, drawn on the item in the container. */
    public val name: String? = null,
    public val lore: List<String> = emptyList(),
    public val enchant: Map<String, Int> = emptyMap(),
)
