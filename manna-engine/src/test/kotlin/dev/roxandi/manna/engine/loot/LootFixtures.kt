// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.loot

import dev.roxandi.manna.engine.domain.LootEntry
import dev.roxandi.manna.engine.domain.LootPool
import dev.roxandi.manna.engine.domain.LootSource
import dev.roxandi.manna.engine.domain.LootTable
import dev.roxandi.quill.core.SeededRandom
import dev.roxandi.quill.core.value.QId

/**
 * The tables and the sources of the tests of the roller, built in code so that every case of the rules stays visible.
 * Nothing here keeps state: a test builds the fake it needs and passes it around.
 */
internal object LootFixtures {
    const val SEED: Long = 7_242L

    /** The stream of a roll of a drop with [seed] (R-TIME-03). */
    fun stream(seed: Long = SEED) = SeededRandom(seed).fork(LootRoller.LOOT_KEY)

    /** An id of an item as the compiler writes it: a bare path is of `minecraft`. */
    fun id(text: String): QId = if (':' in text) QId(text.substringAfter(':'), text.substringBefore(':')) else QId(text)

    /** An entry of a source; every key has the default of DSL section 4 unless a case sets it. */
    fun entry(
        index: Int,
        source: LootSource = LootSource.ITEM,
        item: String = "minecraft:diamond",
        amount: IntRange = 1..1,
        weight: Double = 1.0,
        rarity: String = "common",
        unique: Boolean = false,
        max: Int? = null,
        whenCondition: String? = null,
        table: String? = null,
        loot: String? = null,
    ): LootEntry =
        LootEntry(
            index = index,
            source = source,
            item = if (source == LootSource.ITEM) id(item) else null,
            bytes = if (source == LootSource.BYTES) "AQID" else null,
            table = table,
            loot = loot,
            reward = if (source == LootSource.REWARD) listOf("give {taker} diamond 1") else emptyList(),
            amount = amount,
            name = null,
            lore = emptyList(),
            enchant = emptyMap(),
            weight = weight,
            rarity = rarity,
            unique = unique,
            max = max,
            whenCondition = whenCondition,
            icon = if (source == LootSource.REWARD) id("minecraft:paper") else null,
        )

    fun pool(
        entries: List<LootEntry>,
        weight: Double = 1.0,
        whenCondition: String? = null,
    ): LootPool = LootPool(weight, whenCondition, entries)

    fun pool(
        entry: LootEntry,
        weight: Double = 1.0,
        whenCondition: String? = null,
    ): LootPool = pool(listOf(entry), weight, whenCondition)

    fun table(
        pools: List<LootPool>,
        id: String? = "test",
        rolls: IntRange = 1..1,
        guaranteed: List<LootEntry> = emptyList(),
    ): LootTable = LootTable(id, rolls, guaranteed, pools)

    fun table(
        pool: LootPool,
        id: String? = "test",
        rolls: IntRange = 1..1,
        guaranteed: List<LootEntry> = emptyList(),
    ): LootTable = table(listOf(pool), id, rolls, guaranteed)

    /** The table of the examples: two pools, five rolls. */
    fun mixed(): LootTable =
        table(
            pools =
                listOf(
                    pool(
                        listOf(entry(0, item = "minecraft:diamond"), entry(1, item = "minecraft:emerald")),
                        weight = 3.0,
                    ),
                    pool(
                        listOf(
                            entry(2, item = "minecraft:bread", amount = 2..4, rarity = "uncommon"),
                            entry(3, item = "minecraft:iron_ingot", amount = 3..5),
                        ),
                    ),
                ),
            rolls = 5..5,
        )

    /**
     * A chain of [depth] tables, keyed by id: the root contains `loot:level2`, that one `loot:level3` and so on, and
     * the last holds a bedrock item. A nested table is found by the id of its `loot:` entry.
     */
    fun chain(depth: Int): Map<String, LootTable> {
        val tables = LinkedHashMap<String, LootTable>()
        tables["root"] = table(id = "root", pool = pool(entry(0, source = LootSource.LOOT, loot = "level2")))
        for (level in 2..depth) {
            val body =
                if (level == depth) {
                    pool(entry(0, item = "minecraft:bedrock"))
                } else {
                    pool(entry(0, source = LootSource.LOOT, loot = "level" + (level + 1)))
                }
            tables["level" + level] = table(id = "level" + level, pool = body)
        }
        return tables
    }

    /** A source that gives the item of the entry in the size the entry asks for. */
    fun items(): LootItemSource = LootItemSource { entry, _ -> RolledItem(entry.item?.format(), entry.amount.first) }

    /** A predicate that holds for every `when` text but [falseTexts]; a null text always holds. */
    fun whenHolds(vararg falseTexts: String): LootWhen = LootWhen { text, _ -> text == null || text !in falseTexts }

    /**
     * The context of a case. A nested table is looked up in [tables] by the path of its place; the external table gives
     * one item per roll; an item stacks to 64; a reward takes its icon from the entry.
     */
    fun context(
        whenCondition: LootWhen = whenHolds(),
        items: LootItemSource = items(),
        maxStack: MaxStackSize = MaxStackSize { 64 },
        tables: Map<String, LootTable> = emptyMap(),
        external: LootSourceProvider = LootSourceProvider { id, _ -> listOf(RolledItem("$id:item", 1)) },
        reward: (LootEntry) -> RewardRef = { entry -> RewardRef(entry.reward, entry.icon?.format()) },
    ): LootContext =
        LootContext(
            whenCondition = whenCondition,
            items = items,
            maxStack = maxStack,
            nested = NestedLootTables { path -> tables[path] ?: error("no nested table at $path") },
            external = external,
            reward = reward,
        )

    /** How often each item, or `entry:<index>` for a line without an item, came out of [runs] rolls of [table]. */
    fun frequencies(
        table: LootTable,
        runs: Int,
        context: LootContext = context(),
        seed: Long = SEED,
    ): Map<String, Int> {
        val roller = LootRoller(context)
        val stream = stream(seed)
        val counts = HashMap<String, Int>()
        repeat(runs) {
            val seen = HashSet<String>()
            roller.roll(table, stream).forEach { line ->
                val key = line.itemId ?: "entry:${line.entryIndex}"
                if (seen.add(key)) counts.merge(key, 1, Int::plus)
            }
        }
        return counts
    }
}
