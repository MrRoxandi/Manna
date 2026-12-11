package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.domain.RevealClock
import dev.roxandi.quill.core.RandomSource

private const val DRAWN_KEY_OFFSET = 1L

/**
 * Applies a [RevealPlan] in real time (R-REV-06…R-REV-09). It holds no clock: the caller says how much unpaused time
 * passed since the last call, so a paused reveal neither loses nor accumulates time (R-REV-06).
 *
 * With a fixed pace the delay before each item comes from the plan. With a scale formula the delay is drawn when its
 * item starts, on the snapshot of that moment (R-REV-07). A pause of `waves` is its own delay and the clock does not
 * pause it; neither does the clock pause the waiting for a free slot (R-REV-08).
 */
public class RevealRunner(
    private val plan: RevealPlan,
    private val clock: RevealClock,
    private val scale: RevealScale,
    private val random: RandomSource,
) {
    /** Unpaused time of the reveal. */
    private var elapsed = 0L

    /** Real time of the reveal, paused time included. */
    private var real = 0L

    /** What is left of the delay before the next item, or null when the delay did not start. */
    private var left: Long? = null

    /** The next item of the plan. */
    public var next: Int = 0
        private set

    /** The items that appeared, in order, with the moment of each (R-AUD-01). */
    public val revealed: MutableList<RevealedItem> = ArrayList()

    /** The items that appeared, in order. */
    public val items: List<RevealItem> get() = revealed.map { it.item }

    /** The slots of the items that appeared and were not taken yet. */
    private val held: MutableSet<Int> = HashSet()

    /** The items that came due with no free slot, by their position; they come back when a slot frees (R-REV-08). */
    public val pending: MutableMap<Int, RevealedItem> = LinkedHashMap()

    /** Whether every item appeared. */
    public val finished: Boolean get() = next >= plan.size && pending.isEmpty()

    /** Whether the clock is paused now; only `while_viewed` and `while_near` pause (R-REV-06). */
    public fun isPaused(facts: RevealFacts): Boolean =
        when (clock) {
            RevealClock.ALWAYS -> false
            RevealClock.WHILE_VIEWED -> facts.viewers <= 0
            RevealClock.WHILE_NEAR -> facts.nearby <= 0
        }

    /**
     * Moves the reveal [passedMillis] of unpaused time and returns the items that appeared, in order. Unpaused time
     * counts through a clock pause, so when the pause ends the reveal goes on as if it never happened.
     */
    public fun advance(
        passedMillis: Long,
        facts: RevealFacts,
    ): List<RevealedItem> {
        require(passedMillis >= 0) { "time cannot go back: $passedMillis" }
        real += passedMillis
        if (plan.instant || isPaused(facts)) return if (plan.instant) instant() else emptyList()
        return trickle(passedMillis, facts)
    }

    private fun trickle(
        passedMillis: Long,
        facts: RevealFacts,
    ): List<RevealedItem> {
        val out = ArrayList<RevealedItem>()
        var budget = passedMillis
        while (next < plan.size) {
            val wait = left ?: delayBefore(next, facts).also { left = it }
            if (budget < wait) {
                left = wait - budget
                break
            }
            budget -= wait
            elapsed += wait
            left = null
            out += place(next, plan.items[next])
            next++
        }
        return out
    }

    /** An item that was waiting for [slot] fills it when the slot frees (R-REV-08). */
    public fun release(slot: Int) {
        held -= slot
        val waiting = pending.values.firstOrNull { it.item.slot == slot } ?: return
        pending.remove(waiting.at)
        revealed += waiting.copy(realMillis = real)
    }

    // R-REV-09: every item appears at once.
    private fun instant(): List<RevealedItem> {
        val out = ArrayList<RevealedItem>()
        while (next < plan.size) {
            out += place(next, plan.items[next])
            next++
        }
        return out
    }

    // The delay before item [at]: of the plan, or drawn on the snapshot of this moment (R-REV-07).
    private fun delayBefore(
        at: Int,
        facts: RevealFacts,
    ): Long {
        val pace = plan.pace
        if (pace == null) {
            val spec = if (at == 0) plan.firstDelay ?: plan.interval else plan.interval
            val drawn = sampleInterval(spec, random.fork(DRAWN_KEY_OFFSET))
            return Math.round(drawn / scale.evaluate(facts)).coerceAtLeast(MIN_DELAY)
        }
        val interval = if (at == 0) pace.firstMillis ?: pace.intervalMillis else pace.intervalMillis
        return opening(at) + interval + pauseAt(at)
    }

    private fun opening(at: Int): Long = if (at == 0) plan.openingPause else 0L

    private fun pauseAt(at: Int): Long = plan.pauses[at - 1] ?: 0L

    // R-REV-08: an item the plan could not place waits for a slot; the items after it do not overtake it.
    private fun place(
        at: Int,
        item: RevealItem,
    ): RevealedItem {
        if (item.slot == NO_SLOT) {
            val waiting = RevealedItem(at, item, elapsed, real)
            pending[at] = waiting
            return waiting
        }
        held += item.slot
        val placed = RevealedItem(at, item, elapsed, real)
        revealed += placed
        return placed
    }

    private companion object {
        const val MIN_DELAY = 50L
    }
}

/** One item that appeared, and when. */
public data class RevealedItem(
    /** The position of the item in the plan. */
    public val at: Int,
    public val item: RevealItem,
    /** Unpaused milliseconds from the start of the revealing to the moment the item came due. */
    public val dueMillis: Long,
    /** Real milliseconds from the start of the revealing to the same moment, pauses included (R-AUD-01). */
    public val realMillis: Long,
)
