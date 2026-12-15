// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.LootEntry
import dev.roxandi.manna.engine.domain.LootPool
import dev.roxandi.manna.engine.domain.LootSource
import dev.roxandi.manna.engine.domain.LootTable
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.RawNode

/** Turns the tree of a loot table (DSL section 4) into a [LootTable]; the entries themselves are not rolled here. */
internal class LootCompiler(
    private val reader: NodeReader,
) {
    fun compile(
        id: String?,
        tree: MapNode,
    ): LootTable {
        var next = 0
        val guaranteed = reader.list(tree["guaranteed"]).map { entry(next++, it) }
        val pools =
            reader.list(tree["pools"]).map { node ->
                val pool = checkNotNull(reader.map(node))
                LootPool(
                    weight = reader.requiredNumber(pool["weight"]),
                    whenCondition = reader.text(pool["when"]),
                    entries = reader.list(pool["entries"]).map { entry(next++, it) },
                )
            }
        return LootTable(id, reader.requiredIntRange(tree["rolls"]), guaranteed, pools)
    }

    private fun entry(
        index: Int,
        node: RawNode,
    ): LootEntry {
        val map = reader.map(node)
        val sources = SOURCES.filter { (key, _) -> reader.child(map, key) != null }.map { it.second }
        return LootEntry(
            index = index,
            source =
                when (sources.size) {
                    0 -> LootSource.NONE
                    1 -> sources.single()
                    else -> LootSource.AMBIGUOUS
                },
            item = reader.id(reader.child(map, "item")),
            bytes = reader.text(reader.child(map, "bytes")),
            table = reader.text(reader.child(map, "table")),
            loot = reader.text(reader.child(map, "loot")),
            reward = reader.list(reader.child(map, "reward")).mapNotNull(reader::text),
            amount = reader.requiredIntRange(reader.child(map, "amount")),
            name = reader.text(reader.child(map, "name")),
            lore = reader.list(reader.child(map, "lore")).mapNotNull(reader::text),
            enchant = enchant(reader.child(map, "enchant")),
            weight = reader.requiredNumber(reader.child(map, "weight")),
            rarity = reader.requiredText(reader.child(map, "rarity")),
            unique = reader.requiredBool(reader.child(map, "unique")),
            max = reader.intOrNull(reader.child(map, "max")),
            whenCondition = reader.text(reader.child(map, "when")),
            icon = reader.id(reader.child(map, "icon")),
        )
    }

    private fun enchant(node: RawNode?): Map<String, Int> =
        reader
            .map(node)
            ?.entries
            .orEmpty()
            .mapValues { (_, entry) -> reader.int(entry.value, 0) }
            .toMap()

    private companion object {
        /** The keys of an entry that name its source, and the source each one means (MN-LOOT-004 counts them). */
        val SOURCES: List<Pair<String, LootSource>> =
            listOf(
                "item" to LootSource.ITEM,
                "bytes" to LootSource.BYTES,
                "table" to LootSource.TABLE,
                "loot" to LootSource.LOOT,
                "reward" to LootSource.REWARD,
            )
    }
}
