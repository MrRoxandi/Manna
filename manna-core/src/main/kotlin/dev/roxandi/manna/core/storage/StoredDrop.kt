package dev.roxandi.manna.core.storage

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
)

/** One row of `drop_loot`: a revealed item and the slot it sits in. */
internal data class LootRow(
    val index: Int,
    val item: ByteArray,
    val rarity: String,
    val revealedAt: Long,
    val slot: Int,
) {
    override fun equals(other: Any?): Boolean =
        other is LootRow &&
            index == other.index &&
            item.contentEquals(other.item) &&
            rarity == other.rarity &&
            revealedAt == other.revealedAt &&
            slot == other.slot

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

    fun lootRows(state: DropState): List<LootRow> =
        state.revealedSlots.values.map { item ->
            val step = item.step
            LootRow(
                index = step.itemIndex,
                item =
                    Json
                        .obj(
                            "at" to step.at,
                            "name" to step.itemName,
                            "amount" to step.amount,
                            "taken" to item.taken,
                        ).toByteArray(),
                rarity = step.rarity,
                revealedAt = item.revealedAt,
                slot = step.slot,
            )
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
                revealedSlots = loot.associate { row -> row.slot to revealed(row) },
            )
        return state to (json.long("saved_at") ?: since)
    }

    private fun revealed(row: LootRow): RevealedItem {
        val item = Json.read(row.item.decodeToString())
        return RevealedItem(
            step =
                RevealStep(
                    at = item.long("at") ?: 0,
                    slot = row.slot,
                    itemIndex = row.index,
                    itemName = item.text("name").orEmpty(),
                    amount = item.int("amount"),
                    rarity = row.rarity,
                ),
            revealedAt = row.revealedAt,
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
