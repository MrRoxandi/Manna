// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.domain.RevealClock
import dev.roxandi.manna.engine.domain.RevealOrder
import dev.roxandi.manna.engine.domain.SlotOrder
import dev.roxandi.manna.engine.limit.DenyReason
import dev.roxandi.quill.core.value.Distribution
import dev.roxandi.quill.testkit.SeededRandom
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class RevealCoverageTest {
    @Test
    @Tag("R-REV-02")
    fun `a distributed interval answers at each end and refuses a name that is not a number`() {
        val uniform = sampleInterval(IntervalSpec.Distributed(Distribution.Uniform(1.0, 1.0)), SeededRandom(1))
        uniform shouldBe 1L
        val normal = sampleInterval(IntervalSpec.Distributed(Distribution.Normal(5.0, 0.0)), SeededRandom(1))
        normal shouldBe 5L
        val badDeviation = sampleInterval(IntervalSpec.Distributed(Distribution.Normal(7.0, -1.0)), SeededRandom(1))
        badDeviation shouldBe 7L
        val reversed = sampleInterval(IntervalSpec.Distributed(Distribution.Uniform(10.0, 5.0)), SeededRandom(1))
        (reversed in 5L..10L) shouldBe true
        val weightedValue =
            sampleInterval(
                IntervalSpec.Distributed(Distribution.Weighted(mapOf("3" to 1.0))),
                SeededRandom(1),
            )
        weightedValue shouldBe 3L
        shouldThrow<IllegalStateException> {
            sampleInterval(
                IntervalSpec.Distributed(Distribution.Weighted(mapOf("bad" to 1.0))),
                SeededRandom(1),
            )
        }
    }

    @Test
    @Tag("R-REV-05")
    fun `waves with a pause at each end count only the items that are left`() {
        val settings =
            RevealGoldenTest().settings().copy(
                order = RevealOrder.AS_ROLLED,
                waves =
                    listOf(
                        RevealWave(pause = 2_000L),
                        RevealWave(count = 2),
                        RevealWave(pause = 3_000L),
                        RevealWave(rest = true),
                        RevealWave(pause = 4_000L),
                    ),
            )
        val plan = RevealPlanner(settings, SeededRandom(1)).plan(List(5) { RevealLoot(it) })

        plan.openingPause shouldBe 2_000L
        plan.pauses shouldBe mapOf(1 to 3_000L, 4 to 4_000L)
        plan.size shouldBe 5
    }

    @Test
    @Tag("R-REV-04")
    fun `spread and placeholders cover a window of several rows`() {
        val plan =
            RevealPlanner(
                RevealSettings(
                    order = RevealOrder.AS_ROLLED,
                    slots = SlotOrder.SPREAD,
                    placeholders = "gray_pane",
                    slotsTotal = 27,
                ),
                SeededRandom(2),
            ).plan(List(6) { RevealLoot(it) })

        plan.items
            .map { it.slot }
            .toSet()
            .size shouldBe 6
        plan.placeholders shouldHaveSize 21
        (plan.items.map { it.slot } + plan.placeholders).sorted() shouldBe (0 until 27).toList()
    }

    @Test
    @Tag("R-REV-05")
    fun `waves without a count, with zero and beyond the loot keep the plan finite`() {
        val settings =
            RevealGoldenTest().settings().copy(
                order = RevealOrder.AS_ROLLED,
                waves = listOf(RevealWave(count = 0), RevealWave(), RevealWave(count = 99), RevealWave(rest = true)),
            )

        RevealPlanner(settings, SeededRandom(1)).plan(List(4) { RevealLoot(it) }).size shouldBe 4
        SlotLayout.hasPlaceholders("none") shouldBe false
        SlotLayout.hasPlaceholders("") shouldBe false
        SlotLayout.hasPlaceholders("gray_pane") shouldBe true
    }

    @Test
    @Tag("R-REV-07")
    fun `a scale outside the limits is clamped and a blank formula falls back`() {
        val clock =
            dev.roxandi.quill.core
                .SystemClock()

        RevealScale("0", clock).evaluate(RevealSnapshot(0, 0, SeededRandom(1))) shouldBe MIN_SCALE
        RevealScale("9", clock).evaluate(RevealSnapshot(0, 0, SeededRandom(1))) shouldBe MAX_SCALE
        RevealScale("", clock).evaluate(RevealSnapshot(0, 0, SeededRandom(1))) shouldBe SCALE_FALLBACK
    }

    @Test
    @Tag("R-REV-07")
    fun `a drawn plan has no fixed moments and an empty runner has nothing to place`() {
        val drawn =
            RevealPlanner(
                RevealSettings(interval = IntervalSpec.Fixed(1L)),
                SeededRandom(1),
                drawn = true,
            ).plan(List(2) { RevealLoot(it) })
        val runner =
            RevealRunner(
                drawn,
                RevealClock.ALWAYS,
                RevealScale.one(
                    dev.roxandi.quill.core
                        .SystemClock(),
                ),
                SeededRandom(1),
            )

        shouldThrow<IllegalArgumentException> { drawn.fixedMoments(0L) }
        runner.waitForSlot(0) shouldBe null
        RevealScale(
            " ",
            dev.roxandi.quill.core
                .SystemClock(),
        ).evaluate(RevealSnapshot(0, 0, SeededRandom(1))) shouldBe
            SCALE_FALLBACK
        RevealStep(emptyList(), listOf(Taken("p", RevealItem(0), 1L)), emptyList(), emptyMap()).isEmpty shouldBe false
    }

    @Test
    @Tag("R-REV-06")
    fun `an empty step is empty and a paused runner reports the pause`() {
        val plan = RevealPlanner(RevealSettings(), SeededRandom(1)).plan(emptyList())
        val runner =
            RevealRunner(
                plan,
                RevealClock.ALWAYS,
                RevealScale.one(
                    dev.roxandi.quill.core
                        .SystemClock(),
                ),
                SeededRandom(1),
            )

        RevealStep(emptyList(), emptyList(), emptyList(), emptyMap()).isEmpty shouldBe true
        RevealStep(listOf(RevealItem(0)), emptyList(), emptyList(), emptyMap()).isEmpty shouldBe false
        RevealStep(emptyList(), emptyList(), emptyList(), mapOf("p" to emptySet())).isEmpty shouldBe false
        RevealStep(emptyList(), emptyList(), listOf(Refused("p", 0, DenyReason.REACTION)), emptyMap()).isEmpty shouldBe
            false
        runner.advance(1L, RevealSnapshot(1, 1, SeededRandom(1))).shouldBeEmpty()
        plan.withWindow(0 until 9).window shouldBe (0 until 9)
    }
}
