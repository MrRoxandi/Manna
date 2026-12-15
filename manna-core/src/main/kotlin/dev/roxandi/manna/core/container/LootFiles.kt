// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.container

import dev.roxandi.manna.engine.domain.LootEntry
import dev.roxandi.manna.engine.domain.LootTable
import org.bukkit.inventory.ItemStack
import java.util.Base64

/**
 * The text side of `/manna loot from-chest` (R-CMD-05): the items of a chest become `bytes` entries of a pool, written
 * as text next to what the file holds, so the comments and the layout of an existing file stay as they are.
 */
internal object LootFiles {
    private const val POOLS = "pools:"
    private val TOP_KEY = Regex("^[A-Za-z_][\\w-]*:.*")

    /** The `bytes` entry of [stack]: the whole stack with its components, and how many of it to give. */
    fun entry(stack: ItemStack): String =
        "      - { bytes: \"${Base64.getEncoder().encodeToString(
            stack.serializeAsBytes(),
        )}\", amount: ${stack.amount} }"

    /** The text of a new table with one pool of [stacks]. */
    fun create(
        pool: String?,
        stacks: List<ItemStack>,
    ): String =
        (listOf("config-version: 1", "rolls: 1..3", POOLS) + block(pool, stacks)).joinToString("\n", postfix = "\n")

    /**
     * [existing] with a pool of [stacks] added to its `pools:` list, or null when `pools:` is not a block list. Only
     * lines are inserted: nothing of the file is rewritten.
     */
    fun append(
        existing: String,
        pool: String?,
        stacks: List<ItemStack>,
    ): String? {
        val eol = if ("\r\n" in existing) "\r\n" else "\n"
        val lines = existing.split(eol).toMutableList()
        val start = lines.indexOfFirst { it.trimEnd() == POOLS }
        if (start < 0) return null
        val next = (start + 1 until lines.size).firstOrNull { TOP_KEY.matches(lines[it]) } ?: lines.size
        var at = next
        while (at > start + 1 && (lines[at - 1].isBlank() || lines[at - 1].trimStart().startsWith("#"))) at--
        lines.addAll(at, block(pool, stacks))
        return lines.joinToString(eol)
    }

    /** The ids of the tables with a `bytes` entry that does not decode to an item: `MN-LOOT-002`. */
    fun undecodable(tables: Map<String, LootTable>): List<String> =
        tables
            .filter { (_, table) -> (table.guaranteed + table.pools.flatMap { it.entries }).any(::broken) }
            .keys
            .toList()

    private fun broken(entry: LootEntry): Boolean = entry.bytes?.let { LootItems.decode(it) == null } ?: false

    private fun block(
        pool: String?,
        stacks: List<ItemStack>,
    ): List<String> = listOfNotNull(pool?.let { "  # $it" }, "  - weight: 1", "    entries:") + stacks.map(::entry)
}
