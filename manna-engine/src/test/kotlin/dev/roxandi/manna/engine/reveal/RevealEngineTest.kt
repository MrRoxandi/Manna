// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.domain.RevealClock
import dev.roxandi.manna.engine.domain.RevealOrder
import dev.roxandi.manna.engine.domain.SlotOrder
import dev.roxandi.manna.engine.limit.AnomalyDetector
import dev.roxandi.manna.engine.limit.AnomalyFlag
import dev.roxandi.manna.engine.limit.AnomalySettings
import dev.roxandi.manna.engine.limit.DenyReason
import dev.roxandi.manna.engine.limit.TakeLimit
import dev.roxandi.manna.engine.limit.TakeLimiter
import dev.roxandi.quill.testkit.SeededRandom
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.maps.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

private fun facts(
    viewers: Int = 1,
    nearby: Int = 1,
): RevealSnapshot = RevealSnapshot(viewers, nearby, SeededRandom(1))

/** `nearby` low enough that the `1 + clamp(nearby - 1, 0, 6) * 0.1` scale of the plan is exactly one. */
private fun calm(): RevealSnapshot = RevealSnapshot(0, 0, SeededRandom(1))

private fun engineWith(
    plan: RevealPlan,
    clock: RevealClock = RevealClock.ALWAYS,
    limiter: TakeLimiter = TakeLimiter(TakeLimit(minReaction = 0)),
    anomalies: AnomalyDetector = AnomalyDetector(),
): RevealEngine {
    val fixed = VirtualClock(1_000_000L)
    return RevealEngine(plan, clock, RevealScale(Scales.BY_NEARBY, fixed), SeededRandom(1), limiter, anomalies)
}

/** The slot the plan gives to the item whose loot record is [lootIndex]. */
private fun RevealPlan.slotOf(lootIndex: Int): Int = items.single { it.lootIndex == lootIndex }.slot

/** The revealing of one drop from end to end on one deterministic seed (S-09, S-10 at the level of the engine). */
class RevealEngineTest {
    private fun slowPlan(
        interval: Long = 1_000L,
        first: Long = interval,
        slots: Int = 9,
        count: Int = 6,
    ): RevealPlan =
        RevealPlanner(
            RevealSettings(
                interval = IntervalSpec.Fixed(interval),
                firstDelay = IntervalSpec.Fixed(first),
                order = RevealOrder.AS_ROLLED,
                slots = SlotOrder.SEQUENTIAL,
                slotsTotal = slots,
            ),
            SeededRandom(4),
        ).plan(List(count) { RevealLoot(it) })

    /** The plan the engine runs: its pace is fixed, so no delay is drawn at revealing (R-REV-07). */
    private fun timed(plan: RevealPlan): RevealPlan =
        plan.copy(
            pace =
                DelayPace(
                    (plan.interval as IntervalSpec.Fixed).millis,
                    (plan.firstDelay as? IntervalSpec.Fixed)?.millis,
                ),
        )

    @Test
    @Tag("R-REV-08")
    fun `S-10 one row of the container holds nine items and the rest wait for a take`() {
        val plan = slowPlan(slots = 9, count = 14)
        val engine = engineWith(timed(plan))

        engine.step(9_000L, calm()).revealed shouldHaveSize 9
        engine.slots.keys shouldBe (0 until 9).toSet()
        engine.step(30_000L, calm()).revealed shouldBe emptyList()
        engine.finished shouldBe false

        val freed = plan.items.first().slot
        val taken = engine.step(30_200L, calm(), listOf(Attempt("Steve", freed, 30_200L)))
        taken.taken.single().item shouldBe plan.items.first()
        engine.slots.size shouldBe 9
        engine.slots shouldContainKey freed
        engine.finished shouldBe false
        engine.slots.values
            .map { it.item.lootIndex }
            .sorted() shouldBe
            plan.items
                .drop(1)
                .take(9)
                .map { it.lootIndex }
                .sorted()
    }

    @Test
    @Tag("R-PROT-05")
    @Tag("R-AUD-01")
    fun `a take records its reaction and refuses the next click sooner than the interval`() {
        val range = ReadClock
        val plan = timed(slowPlan(interval = 100L, first = 1_000L))
        val engine =
            RevealEngine(
                plan,
                RevealClock.ALWAYS,
                RevealScale("1", range),
                SeededRandom(1),
                TakeLimiter(TakeLimit(perSecond = 3, minInterval = 150, minReaction = 0)),
            )

        engine.step(1_000L, calm()).revealed shouldHaveSize 1
        val first = engine.step(1_050L, calm(), listOf(Attempt("Steve", plan.slotOf(0), 1_050L))).taken.single()
        first.reactionMs shouldBe 50L
        engine.step(1_100L, calm())
        val refused = engine.step(1_100L, calm(), listOf(Attempt("Steve", plan.slotOf(1), 1_100L))).denied.single()
        refused.reason shouldBe DenyReason.INTERVAL
        engine.history.getValue("Steve").takes shouldContainExactly listOf(1_050L)
    }

    @Test
    @Tag("R-PROT-05")
    fun `a click on a slot without an item is refused and a click on it again is allowed`() {
        val plan = timed(slowPlan())
        val engine = engineWith(plan)

        val empty = engine.step(1_000L, calm(), listOf(Attempt("Steve", 20, 1_001L)))
        empty.denied.single().reason shouldBe DenyReason.REACTION
        empty.taken shouldBe emptyList()

        // The first item of the plan appeared at the start, a thousand milliseconds before this click.
        val item = engine.step(1_000L, calm(), listOf(Attempt("Steve", 0, 1_001L))).taken.single()
        item.player shouldBe "Steve"
        // Only the first item of the plan appeared, so the rest of the container is empty.
        engine.slots.size shouldBe 0
        engine.finished shouldBe false
    }

    @Test
    @Tag("R-AUD-03")
    fun `a flag is raised once per player and drop`() {
        val plan = slowPlan(interval = 1_000L, slots = 27, count = 12)
        // Clicked exactly once a second, this bot is also a rhythm; only the fast reactions are counted here.
        val engine =
            engineWith(
                timed(plan),
                anomalies = AnomalyDetector(AnomalySettings(fastCount = 1, rhythmMs = 0L)),
            )
        var flagged = 0

        for (index in 0 until 6) {
            val at = 1_000L + index * 1_000L
            val step = engine.step(at, calm(), listOf(Attempt("Bot", plan.slotOf(index), at)))
            step.taken shouldHaveSize 1
            flagged += if (AnomalyFlag.FAST_REACTION in step.flagged.getOrDefault("Bot", emptySet())) 1 else 0
        }

        flagged shouldBe 1
        engine.history.getValue("Bot").flags shouldBe setOf(AnomalyFlag.FAST_REACTION)
    }

    @Test
    @Tag("R-AUD-03")
    fun `a second player is flagged on their own`() {
        val plan = slowPlan(interval = 1_000L, slots = 27, count = 8)
        val engine =
            engineWith(
                timed(plan),
                limiter = TakeLimiter(TakeLimit(perSecond = 1, minInterval = 0, minReaction = 0)),
                anomalies = AnomalyDetector(AnomalySettings(deniedCount = 1)),
            )
        engine.step(2_000L, calm())
        engine.step(2_100L, calm(), listOf(Attempt("Alex", plan.slotOf(0), 2_100L))).taken shouldHaveSize 1
        // The bucket of Alex is empty in the same moment, so the second click is refused.
        val denied = engine.step(2_101L, calm(), listOf(Attempt("Alex", plan.slotOf(1), 2_101L)))

        denied.denied.single().reason shouldBe DenyReason.RATE
        denied.flagged shouldBe mapOf("Alex" to setOf(AnomalyFlag.RATE_LIMITED))
        engine.history.getValue("Alex").denials shouldBe 1
    }

    @Test
    @Tag("R-REV-06")
    fun `S-09 the engine follows the view clock of the plan`() {
        val engine = engineWith(timed(slowPlan()), clock = RevealClock.WHILE_VIEWED)

        engine.step(1_000L, facts(viewers = 1)).revealed shouldHaveSize 1
        engine.step(31_000L, facts(viewers = 0)).revealed shouldBe emptyList()
        engine.step(31_999L, facts(viewers = 1)).revealed shouldBe emptyList()
        engine.step(32_000L, facts(viewers = 1)).revealed shouldHaveSize 1
    }

    @Test
    @Tag("R-REV-01")
    fun `an engine needs a non-negative start and a clock that never goes back`() {
        val engine = engineWith(timed(slowPlan()))

        runCatching { engine.step(-1L, calm()) }.isFailure shouldBe true
        engine.step(5_000L, calm())
        runCatching { engine.step(4_000L, calm()) }.isFailure shouldBe true
        engine.step(5_000L, calm()).isEmpty shouldBe true
    }

    private companion object {
        val ReadClock: VirtualClock = VirtualClock(1_000_000L)
    }
}
