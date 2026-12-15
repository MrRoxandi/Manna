// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.container

import dev.roxandi.manna.api.registry.LootProviders
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.LootTable
import dev.roxandi.manna.engine.loot.LootContext
import dev.roxandi.manna.engine.loot.LootOrigin
import dev.roxandi.manna.engine.loot.LootRoller
import dev.roxandi.manna.engine.loot.MaxStackSize
import dev.roxandi.manna.engine.loot.RewardRef
import dev.roxandi.manna.engine.loot.RolledEntry
import dev.roxandi.manna.engine.loot.RolledItem
import dev.roxandi.manna.engine.machine.RevealStep
import dev.roxandi.manna.engine.reveal.RevealLoot
import dev.roxandi.manna.engine.reveal.RevealPlanner
import dev.roxandi.manna.engine.reveal.RevealSettings
import dev.roxandi.manna.engine.reveal.machineSteps
import dev.roxandi.quill.core.SeededRandom
import org.bukkit.Location
import java.util.Base64

/** One rolled entry of a drop as the container shows it and the database keeps it (R-LOOT-01). */
internal data class LootItem(
    val index: Int,
    val itemId: String?,
    val amount: Int,
    val rarity: String,
    /** Base64 of `ItemStack.serializeAsBytes()` for a `bytes:` entry. */
    val bytes: String? = null,
    val name: String? = null,
    val lore: List<String> = emptyList(),
    val enchant: Map<String, Int> = emptyMap(),
    /** The actions of a reward; a reward is an icon in its slot (R-LOOT-06). */
    val reward: List<String>? = null,
    val icon: String? = null,
    /** The UUID assigned at opening for personal loot, retained across restarts. */
    val owner: String? = null,
) {
    /** What `reveal{item}` and `take` report as `item.name`. */
    val label: String get() = name ?: itemId ?: icon ?: "reward"

    companion object {
        fun of(entry: RolledEntry): LootItem {
            val reward = (entry.origin as? LootOrigin.Reward)?.ref
            return LootItem(
                index = entry.index,
                itemId = entry.itemId,
                amount = entry.amount,
                rarity = entry.rarity,
                bytes = entry.bytes,
                name = entry.name,
                lore = entry.lore,
                enchant = entry.enchant,
                reward = reward?.actions,
                icon = reward?.icon,
            )
        }
    }
}

/** The loot of a drop and the steps of its reveal plan, both from the seed of the drop (R-TIME-03). */
internal data class PreparedLoot(
    val items: List<LootItem>,
    val steps: List<RevealStep>,
    /** The empty slots that hold placeholders when revealing starts (R-REV-04). */
    val placeholders: List<Int>,
)

/**
 * Rolls the loot of a drop once (R-LOOT-01) and plans its reveal (R-REV-01). A `when` of a pool or an entry is a
 * condition of the drop context, asked of `test` (R-LOOT-03); without one it is false, the safe side.
 */
internal class LootPreparer(
    private val tables: Map<String, LootTable>,
    private val items: ItemResolver = ItemResolver(),
    private val providers: LootProviders = LootProviders(),
    private val locate: (DropPoint) -> Location? = { null },
    private val warn: (String) -> Unit = {},
) {
    private val missing = HashSet<String>()

    private val stacks =
        object : MaxStackSize {
            override fun of(itemId: String) = items.maxStack(itemId)

            override fun ofBytes(bytes: String) = LootItems.decode(bytes)?.maxStackSize ?: 1
        }

    private fun roller(
        at: Location?,
        test: (String) -> Boolean,
    ) = LootRoller(
        LootContext(
            whenCondition = { text, _ -> text == null || test(text) },
            items = { entry, rand ->
                val range = entry.amount
                val amount = range.first + if (range.last > range.first) rand.nextInt(range.count()) else 0
                RolledItem(entry.item?.format(), amount, entry.bytes)
            },
            maxStack = stacks,
            nested = { id -> tables[id] ?: throw IllegalArgumentException("no loot table $id") },
            external = { table, _ -> external(table, at) },
            reward = { entry -> RewardRef(entry.reward, entry.icon?.format()) },
        ),
    )

    /** Rolls [type] for the drop of [seed]. */
    fun roll(
        type: DropType,
        seed: Long,
        at: DropPoint? = null,
        test: (String) -> Boolean = { false },
    ): List<LootItem> =
        roller(at?.let(locate), test).roll(type.loot, SeededRandom(seed).fork(LootRoller.LOOT_KEY)).map(LootItem::of)

    // R-LOOT-05: the items of a `table:` entry, stored as bytes so they survive a restart as they were rolled.
    private fun external(
        table: String,
        at: Location?,
    ): List<RolledItem> {
        val provider = providers[table.substringBefore(':')]
        if (provider == null) {
            if (missing.add(table)) warn("MN-BRG-001: the table $table needs a loot bridge whose plugin is not enabled")
            return emptyList()
        }
        return provider.roll(table.substringAfter(':'), at).map {
            RolledItem(null, it.amount, Base64.getEncoder().encodeToString(it.serializeAsBytes()))
        }
    }

    /** Rolls the table [id] alone, as `/manna loot roll` does; null without such a table. */
    fun rollTable(
        id: String,
        seed: Long,
    ): List<LootItem>? =
        tables[id]?.let { table -> roller(null) { false }.roll(table, SeededRandom(seed)).map(LootItem::of) }

    /** The plan of [items], the same for the same seed before and after a restart. */
    fun plan(
        type: DropType,
        seed: Long,
        items: List<LootItem>,
    ): PreparedLoot {
        val loot = items.map { RevealLoot(it.index, rarity = it.rarity, amount = it.amount, name = it.label) }
        val plan =
            RevealPlanner(
                RevealSettings.of(type.reveal, type.container),
                SeededRandom(seed).fork(REVEAL_KEY),
            ).plan(loot)
        return PreparedLoot(items, plan.machineSteps(), plan.placeholders)
    }

    private companion object {
        /** The key of the stream of a drop that gives its reveal plan (R-TIME-03). */
        const val REVEAL_KEY = 2L
    }
}
