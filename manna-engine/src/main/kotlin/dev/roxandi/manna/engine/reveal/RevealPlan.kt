// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.domain.SlotOrder
import dev.roxandi.quill.core.MILLIS_PER_TICK

private const val COMMON_RANK = 0
private const val UNCOMMON_RANK = 1
private const val RARE_RANK = 2
private const val EPIC_RANK = 3
private const val LEGENDARY_RANK = 4

/** The rarity that `rare_last` moves to the end of the plan (R-REV-03). */
public const val RARE_RARITY: String = "rare"

/** Where a rarity stands between `common` and `legendary` (DSL section 5, R-LOOT-07); a value from a mod is
 * `common`. */
public fun rarityRank(rarity: String): Int =
    when (rarity.trim().lowercase()) {
        "uncommon" -> UNCOMMON_RANK
        RARE_RARITY -> RARE_RANK
        "epic" -> EPIC_RANK
        "legendary" -> LEGENDARY_RANK
        else -> COMMON_RANK
    }

/** One record of the queue the roller made (P0-08); only what the plan reads of it is needed here. */
public data class RevealLoot(
    public val index: Int,
    /** The layer of a roll where indexes may repeat, such as `bytes` split into stacks (R-LOOT-08). */
    public val layer: Int = 0,
    public val rarity: String = "common",
    /** The stack size; a slot holds one stack (R-REV-21). */
    public val amount: Int = 1,
    public val name: String = "",
)

/** A slot that belongs to no item: the plan had more items than free slots. */
public const val NO_SLOT: Int = -1

/** One appearance of one record, placed in a slot: what `reveal{item}` reports (R-REV-10). */
public data class RevealItem(
    public val lootIndex: Int,
    public val layer: Int = 0,
    public val name: String = "",
    public val amount: Int = 1,
    public val rarity: String = "common",
    public val slot: Int = NO_SLOT,
)

/**
 * The delay of the items, in whole milliseconds: [firstMillis] is the delay before the first item and null means
 * [intervalMillis], the delay before every next one (R-REV-02).
 */
public data class DelayPace(
    public val intervalMillis: Long,
    /** Null when the first item follows [intervalMillis] (R-REV-02). */
    public val firstMillis: Long?,
)

/**
 * The plan of revealing, built once from the rolled loot and the settings (R-REV-01). It is immutable and a copy of it
 * shares everything it holds, so a restart continues the plan it saved (R-PERS-02, R-TIME-03).
 *
 * @param pace null when the delays follow from a scale formula and [RevealRunner] draws each of them (R-REV-07)
 * @param pauses the total pause when a run of `waves` ends, by the position of its last item (R-REV-05)
 */
public data class RevealPlan(
    public val mode: RevealMode,
    public val items: List<RevealItem>,
    /** The pause of `waves` before the first item (R-REV-05). */
    public val openingPause: Long = 0L,
    public val pauses: Map<Int, Long> = emptyMap(),
    public val slots: SlotOrder = SlotOrder.RANDOM,
    /** The slots the plan may use, both ends included. */
    public val window: IntRange = 0 until items.size,
    /** The empty slots of the placeholders when revealing starts (R-REV-04). */
    public val placeholders: List<Int> = emptyList(),
    /** The interval of the delay, kept for a plan that draws its delays at revealing (R-REV-07). */
    public val interval: IntervalSpec = IntervalSpec.Fixed(0L),
    /** Null means [interval]; kept for the drawn plan and for the first item (R-REV-02). */
    public val firstDelay: IntervalSpec? = null,
    public val pace: DelayPace? = DelayPace(intervalMillis = 0L, firstMillis = null),
) {
    public val size: Int get() = items.size

    /** All the items appear in one step (R-REV-09). */
    public val instant: Boolean get() = mode == RevealMode.INSTANT

    /** The delays are drawn on the speed snapshot of every item rather than fixed here. */
    public val drawsDelays: Boolean get() = !instant && pace == null

    /** A copy with a window that spans the container, for a runner or a saved state. */
    public fun withWindow(range: IntRange): RevealPlan = copy(window = range)

    /** The pauses that end before the item [at]. */
    internal fun pauseBefore(at: Int): Long = pauses.entries.filter { it.key < at }.sumOf { it.value }

    /** The pause that follows the last item; nothing waits for it, but a save keeps it (R-REV-05). */
    public val trailingPause: Long get() = pauses[size - 1] ?: 0L

    /**
     * The moment of every item, in unpaused milliseconds from [start]: the delay [firstMillis] before the first item
     * and no more than [firstMillis] after it, then the delay [intervalMillis] before each of the next ones, plus the
     * pauses that ended before it (R-REV-02, R-REV-05).
     */
    internal fun moments(
        start: Long,
        intervalMillis: Long,
        firstMillis: Long,
    ): List<Long> =
        indices.map { at ->
            val due = start + openingPause + firstMillis + at * intervalMillis
            due + pauseBefore(at)
        }

    /** The positions of the items; a member called `items` would hide the parameter of [moments]. */
    private val indices: IntRange get() = items.indices

    /** The moments of the items from the fixed delays of the plan. */
    internal fun fixedMoments(start: Long): List<Long> {
        val pace = requireNotNull(pace) { "the plan draws its delays at revealing; see RevealRunner" }
        return moments(start, pace.intervalMillis, pace.firstMillis ?: pace.intervalMillis)
    }

    /**
     * The delay before each item in whole ticks, as the machine and the storage count them (R-REV-02): a pause is a
     * delay of its own, and a delay that is not a whole number of ticks is carried from one item to the next.
     */
    public fun stepTicks(): List<Long> {
        val moments = fixedMoments(0L)
        var from = 0L
        return moments.map { moment ->
            val ticks = moment / MILLIS_PER_TICK - from
            from += ticks
            ticks
        }
    }
}
