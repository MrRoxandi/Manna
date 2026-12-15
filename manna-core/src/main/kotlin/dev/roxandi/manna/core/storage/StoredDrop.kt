// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.storage

import dev.roxandi.manna.core.container.LootItem
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.EndReason
import dev.roxandi.manna.engine.machine.RevealStep
import dev.roxandi.manna.engine.machine.RevealedItem
import dev.roxandi.quill.core.ListNode
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.RawNode
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.core.ScalarType
import dev.roxandi.quill.core.YamlLoader

/** The point of a drop in a world. */
internal data class DropPoint(
    val world: String,
    val x: Double,
    val y: Double,
    val z: Double,
)

/**
 * A drop as the database holds it: the state of the machine and what the runtime needs besides it. [savedAt] is the
 * moment of the write, so a restart knows how long the server was off (R-PERS-03).
 */
internal data class StoredDrop(
    val state: DropState,
    val typeId: String,
    val typeHash: Long,
    val point: DropPoint,
    val seed: Long,
    val caller: String,
    val savedAt: Long,
    val endedAt: Long? = null,
    /** The rolled loot, null until the drop lands (R-LOOT-01). */
    val loot: List<LootItem>? = null,
    /** Who took each loot index and when (R-PROT-06). */
    val takenBy: Map<Int, Taken> = emptyMap(),
)

/** Who took a loot entry, and when. */
internal data class Taken(
    val player: String,
    val at: Long,
)

/**
 * One row of `drop_loot`: a rolled entry, the slot it was revealed in and who took it. An entry not yet revealed has
 * no [revealedAt] and no [slot]; a taken one has [takenBy] and never comes back to its slot (R-PERS-02).
 */
internal data class LootRow(
    val index: Int,
    val item: ByteArray,
    val rarity: String,
    val revealedAt: Long?,
    val slot: Int?,
    val takenBy: String? = null,
    val takenAt: Long? = null,
) {
    override fun equals(other: Any?): Boolean =
        other is LootRow &&
            index == other.index &&
            item.contentEquals(other.item) &&
            rarity == other.rarity &&
            revealedAt == other.revealedAt &&
            slot == other.slot &&
            takenBy == other.takenBy &&
            takenAt == other.takenAt

    override fun hashCode(): Int = 31 * index + item.contentHashCode()
}

/**
 * [DropState] ↔ the columns of `drops` and the rows of `drop_loot` (ARCHITECTURE section 8). What has no column of its
 * own is the JSON of `deadlines`; what a player was doing at the moment (holds, viewers, players near) is not stored,
 * since a restart drops it anyway (R-PERS-02). Read back with Quill's YAML reader, a JSON document being YAML.
 */
internal object DropCodec {
    fun deadlines(drop: StoredDrop): String {
        val state = drop.state
        return Json.obj(
            "saved_at" to drop.savedAt,
            "deadline" to state.deadline,
            "unlocked" to state.unlocked,
            "countdowns" to state.countdownsFired.sorted(),
            "failed" to state.failedConditions.sorted(),
            "reveal_due" to state.revealDue,
            "next_step" to state.nextStep,
            "revealed" to state.revealed,
            "taken" to state.taken,
            "taken_by" to state.takenBy.toSortedMap(),
            "opener" to state.opener,
        )
    }

    /**
     * The rows of every rolled entry of [drop] (R-LOOT-01): not yet revealed, in its slot, or taken. A drop without
     * rolled loot writes its revealed items only.
     */
    fun lootRows(drop: StoredDrop): List<LootRow> {
        val revealed =
            drop.state.revealedSlots.values
                .associateBy { it.step.itemIndex }
        val items = drop.loot?.associateBy(LootItem::index).orEmpty()
        return (items.keys + revealed.keys + drop.takenBy.keys).sorted().map { index ->
            val shown = revealed[index]
            val item = items[index]
            val taken = drop.takenBy[index]
            LootRow(
                index = index,
                item = Json.obj(*(stepFields(shown, item) + itemFields(item))).toByteArray(),
                rarity = shown?.step?.rarity ?: item?.rarity ?: "common",
                revealedAt = shown?.revealedAt,
                slot = shown?.step?.slot,
                takenBy = taken?.player,
                takenAt = taken?.at,
            )
        }
    }

    private fun stepFields(
        shown: RevealedItem?,
        item: LootItem?,
    ): Array<Pair<String, Any?>> =
        arrayOf(
            "at" to shown?.step?.at,
            "name" to (shown?.step?.itemName ?: item?.label),
            "amount" to (shown?.step?.amount ?: item?.amount),
            "taken" to (shown?.taken ?: false),
        )

    private fun itemFields(item: LootItem?): Array<Pair<String, Any?>> =
        if (item == null) {
            emptyArray()
        } else {
            arrayOf(
                "id" to item.itemId,
                "count" to item.amount,
                "bytes" to item.bytes,
                "display" to item.name,
                "lore" to item.lore,
                "enchant" to item.enchant.toSortedMap(),
                "reward" to item.reward,
                "icon" to item.icon,
                "owner" to item.owner,
                "loot" to true,
            )
        }

    /** The rolled loot of [rows], or null when the drop has not rolled it yet; and who took what. */
    fun loot(rows: List<LootRow>): Pair<List<LootItem>?, Map<Int, Taken>> {
        val taken =
            rows.mapNotNull { row -> row.takenBy?.let { row.index to Taken(it, row.takenAt ?: 0) } }.toMap()
        val items =
            rows.sortedBy { it.index }.mapNotNull { row ->
                val json = Json.read(row.item.decodeToString())
                if (!json.bool("loot")) return@mapNotNull null
                LootItem(
                    index = row.index,
                    itemId = json.text("id"),
                    amount = json.int("count"),
                    rarity = row.rarity,
                    bytes = json.text("bytes"),
                    name = json.text("display"),
                    lore = json.texts("lore"),
                    enchant = json.ints("enchant"),
                    reward = (json.entries["reward"]?.value as? ListNode)?.let { json.texts("reward") },
                    icon = json.text("icon"),
                    owner = json.text("owner"),
                )
            }
        return items.takeIf { it.isNotEmpty() } to taken
    }

    /** The state of the columns [id], [phase], [since], [createdAt], [endReason] and the JSON of [deadlines]. */
    @Suppress("LongParameterList")
    fun state(
        id: String,
        phase: String,
        since: Long,
        createdAt: Long,
        endReason: String?,
        deadlines: String,
        loot: List<LootRow>,
    ): Pair<DropState, Long> {
        val json = Json.read(deadlines)
        val state =
            DropState(
                id = id,
                phase = DropPhase.entries.first { it.key == phase },
                since = since,
                createdAt = createdAt,
                deadline = json.long("deadline"),
                unlocked = json.bool("unlocked"),
                countdownsFired = json.longs("countdowns").toSet(),
                failedConditions = json.texts("failed").toSet(),
                revealDue = json.longs("reveal_due"),
                nextStep = json.int("next_step"),
                revealed = json.int("revealed"),
                taken = json.int("taken"),
                takenBy = json.ints("taken_by"),
                opener = json.text("opener"),
                endReason = endReason?.let(::EndReason),
                revealedSlots =
                    loot
                        .filter { it.revealedAt != null && it.slot != null && it.takenBy == null }
                        .associate { row -> row.slot!! to revealed(row) },
            )
        return state to (json.long("saved_at") ?: since)
    }

    private fun revealed(row: LootRow): RevealedItem {
        val item = Json.read(row.item.decodeToString())
        return RevealedItem(
            step =
                RevealStep(
                    at = item.long("at") ?: 0,
                    slot = row.slot ?: 0,
                    itemIndex = row.index,
                    itemName = item.text("name").orEmpty(),
                    amount = item.int("amount"),
                    rarity = row.rarity,
                ),
            revealedAt = row.revealedAt ?: 0,
            taken = item.bool("taken"),
        )
    }
}

/** The little JSON the codec needs: objects of numbers, booleans, text, lists and maps; null is `null`. */
internal object Json {
    fun obj(vararg fields: Pair<String, Any?>): String = write(fields.toMap())

    @Suppress("CyclomaticComplexMethod")
    fun write(value: Any?): String =
        when (value) {
            null -> "null"
            is Boolean, is Int, is Long -> value.toString()
            is Number -> value.toDouble().toString()
            is String -> quote(value)
            is Map<*, *> -> value.entries.joinToString(",", "{", "}") { (k, v) -> quote(k.toString()) + ":" + write(v) }
            is Iterable<*> -> value.joinToString(",", "[", "]") { write(it) }
            else -> quote(value.toString())
        }

    fun read(text: String): MapNode =
        YamlLoader.load("drop", text).root as? MapNode ?: error("not a JSON object: $text")

    private fun quote(text: String): String =
        buildString {
            append('"')
            text.forEach { char ->
                when {
                    char == '"' || char == '\\' -> append('\\').append(char)
                    char < ' ' -> append("\\u%04x".format(char.code))
                    else -> append(char)
                }
            }
            append('"')
        }
}

private fun MapNode.scalar(key: String): String? =
    (entries[key]?.value as? ScalarNode)?.takeIf { it.type != ScalarType.NULL }?.value

private fun MapNode.long(key: String): Long? = scalar(key)?.toLong()

private fun MapNode.int(key: String): Int = scalar(key)?.toInt() ?: 0

private fun MapNode.bool(key: String): Boolean = scalar(key) == "true"

private fun MapNode.text(key: String): String? = scalar(key)

private fun MapNode.items(key: String): List<RawNode> = (entries[key]?.value as? ListNode)?.items.orEmpty()

private fun MapNode.longs(key: String): List<Long> = items(key).map { (it as ScalarNode).value.toLong() }

private fun MapNode.texts(key: String): List<String> = items(key).map { (it as ScalarNode).value }

private fun MapNode.ints(key: String): Map<String, Int> =
    (entries[key]?.value as? MapNode)?.entries.orEmpty().mapValues { (_, entry) ->
        (entry.value as ScalarNode).value.toInt()
    }
