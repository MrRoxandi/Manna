// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.domain.RevealClock
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.value.Distribution
import dev.roxandi.quill.testkit.SeededRandom
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.doubles.shouldBeGreaterThan
import io.kotest.matchers.doubles.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

private fun snapshot(
    viewers: Int,
    nearby: Int,
): RevealSnapshot = RevealSnapshot(viewers, nearby, SeededRandom(1))

class RevealScaleTest {
    @Test
    @Tag("R-REV-07")
    fun `the nearby formula of the tense example speeds the reveal a little`() {
        val scale = scale("1 + clamp(nearby - 1, 0, 6) * 0.1")

        scale.isConstant shouldBe false
        scale.evaluate(snapshot(1, 1)) shouldBe 1.0
        scale.evaluate(snapshot(1, 4)) shouldBe 1.3
        scale.evaluate(snapshot(1, 20)) shouldBe 1.6
    }

    @Test
    @Tag("R-REV-07")
    fun `the speed is limited to a quarter and four`() {
        scale("0.01").evaluate(snapshot(0, 0)) shouldBe MIN_SCALE
        scale("1e9").evaluate(snapshot(0, 0)) shouldBe MAX_SCALE
        scale("1e9").evaluateRaw(snapshot(0, 0)) shouldBe 1e9
        scale("0").evaluate(snapshot(0, 0)) shouldBe MIN_SCALE
        (MIN_SCALE..MAX_SCALE).contains(scale("2.5").evaluate(snapshot(0, 0))) shouldBe true
    }

    @Test
    @Tag("R-REV-07")
    fun `a constant or an empty formula is one`() {
        listOf("1", "1.5", "", "  ").forEach { formula ->
            val scale = scale(formula)
            scale.isConstant shouldBe true
            scale.evaluate(snapshot(3, 9)) shouldBe
                (formula.trim().toDoubleOrNull()?.coerceIn(MIN_SCALE, MAX_SCALE) ?: 1.0)
        }
    }

    @Test
    @Tag("R-REV-07")
    fun `a formula that names another context is refused and stays at one`() {
        val diagnostics = DiagnosticSink()
        val scale = RevealScale("players_near(5)", clock(), diagnostics = diagnostics)

        diagnostics.diagnostics shouldHaveSize 1
        diagnostics.diagnostics
            .single()
            .code.id shouldBe "QL-EXP-001"
        scale.evaluate(snapshot(4, 4)) shouldBe 1.0
    }

    @Test
    @Tag("R-REV-07")
    fun `a formula that fails at evaluation falls back to one and is not stopped by it`() {
        val scale = scale("nearby / viewers")

        scale.evaluate(snapshot(0, 4)) shouldBe 1.0
        scale.evaluate(snapshot(2, 4)) shouldBe 2.0
    }

    @Test
    @Tag("R-REV-07")
    fun `viewers and the number functions read the snapshot`() {
        scale("viewers * 2").evaluate(snapshot(2, 0)) shouldBe 4.0
        scale("nearby").evaluate(snapshot(0, 3)) shouldBe 3.0
        scale("min(nearby, 2)").evaluate(snapshot(0, 5)) shouldBe 2.0
        scale("max(viewers, 3)").evaluate(snapshot(0, 0)) shouldBe 3.0
        scale("abs(nearby - 6)").evaluate(snapshot(0, 2)) shouldBe 4.0
        scale("floor(nearby / 2)").evaluate(snapshot(0, 5)) shouldBe 2.0
        scale("ceil(nearby / 2)").evaluate(snapshot(0, 5)) shouldBe 3.0
        scale("round(nearby / 3)").evaluate(snapshot(0, 5)) shouldBe 2.0
    }

    @Test
    @Tag("R-REV-07")
    fun `random in a formula comes from the snapshot`() {
        val first = snapshot(1, 1)
        val second = snapshot(1, 1)

        scale("2 + random()").evaluateRaw(first) shouldBe
            scale("2 + random()").evaluateRaw(second)
    }

    @Test
    @Tag("R-REV-07")
    fun `a formula is computed before every delay on its own snapshot`() {
        val settings =
            RevealGoldenTest().settings().copy(interval = IntervalSpec.Fixed(1_000L), firstDelay = null)
        val plan = RevealPlanner(settings, SeededRandom(1), drawn = true).plan(List(4) { RevealLoot(it) })
        plan.pace shouldBe null
        val runner = RevealRunner(plan, RevealClock.ALWAYS, scale("nearby"), SeededRandom(2))

        // At 3 players nearby a second of interval is 333 ms.
        withClue("the first delay follows the speed of the moment") {
            runner.advance(332L, snapshot(1, 3)) shouldHaveSize 0
            runner.advance(1L, snapshot(1, 3)) shouldHaveSize 1
        }
        // Two players nearby twice as slow: the next delay is 500 ms, not the 333 of before.
        runner.advance(499L, snapshot(1, 2)) shouldHaveSize 0
        runner.advance(1L, snapshot(1, 2)) shouldHaveSize 1
        // A quarter speed makes a second four seconds, and no slower.
        val slow = RevealRunner(plan, RevealClock.ALWAYS, scale("0.01"), SeededRandom(2))
        slow.advance(3_999L, snapshot(0, 0)) shouldHaveSize 0
        slow.advance(1L, snapshot(0, 0)) shouldHaveSize 1
    }

    @Test
    @Tag("R-REV-07")
    fun `a drawn plan never reveals faster than a tick and is deterministic`() {
        val settings =
            RevealGoldenTest().settings().copy(
                interval = IntervalSpec.Between(200L, 400L),
                firstDelay = IntervalSpec.Fixed(100L),
            )
        val plan = RevealPlanner(settings, SeededRandom(5), drawn = true).plan(List(10) { RevealLoot(it) })
        val fast = scale("4")

        val runner = RevealRunner(plan, RevealClock.ALWAYS, fast, SeededRandom(5))
        runner.advance(49L, snapshot(1, 1)) shouldHaveSize 0
        runner.advance(1L, snapshot(1, 1)) shouldHaveSize 1

        val first = RevealRunner(plan, RevealClock.ALWAYS, scale("1"), SeededRandom(5))
        val second = RevealRunner(plan, RevealClock.ALWAYS, scale("1"), SeededRandom(5))
        val moments =
            (1..40).map {
                val revealed = first.advance(100L, snapshot(1, 1)).map { it.item.lootIndex }
                second.advance(100L, snapshot(1, 1)).map { it.item.lootIndex } shouldBe revealed
                revealed
            }
        moments.flatten() shouldHaveSize 10
    }

    @Test
    @Tag("R-REV-07")
    fun `a weighted interval draws only its positive names in milliseconds`() {
        val weighted =
            Distribution.Weighted(linkedMapOf("800" to 3.0, "2500" to 1.0))
        val stream = SeededRandom(1)
        val draws = List(1_000) { sampleInterval(IntervalSpec.Distributed(weighted), stream) }

        draws.toSet().shouldBe(setOf(800L, 2_500L))
        val share = draws.count { it == 800L } / 1_000.0
        share shouldBeGreaterThan 0.7
        share shouldBeLessThan 0.8
    }

    @Test
    @Tag("R-REV-02")
    fun `a normal interval stays around its mean and in its range`() {
        val normal = Distribution.Normal(1_500.0, 200.0)
        val stream = SeededRandom(1)
        val draws = List(10_000) { sampleInterval(IntervalSpec.Distributed(normal), stream) }

        (draws.average() - 1_500.0).let { kotlin.math.abs(it) shouldBeLessThan 10.0 }
        draws.all { it in 0..2_700 } shouldBe true
        draws.min().toDouble() shouldBeGreaterThan 0.0
    }

    @Test
    @Tag("R-REV-02")
    fun `a uniform interval is inside its ends`() {
        val uniform = Distribution.Uniform(500.0, 700.0)
        val stream = SeededRandom(1)
        val draws = List(10_000) { sampleInterval(IntervalSpec.Distributed(uniform), stream) }

        draws.all { it in 500..700 } shouldBe true
        draws.toSet().size shouldBe 201
    }

    @Test
    @Tag("R-REV-02")
    fun `a range reads both ends and a single value does not move the stream`() {
        val stream = SeededRandom(1)
        val first = sampleInterval(IntervalSpec.Between(1_000L, 1_200L), stream)
        val second = sampleInterval(IntervalSpec.Between(1_200L, 1_000L), SeededRandom(1))

        first shouldBe second
        (1_000L..1_200L).contains(first) shouldBe true
        sampleInterval(IntervalSpec.Between(700L, 700L), SeededRandom(1)) shouldBe 700L
        sampleInterval(IntervalSpec.Fixed(42L), SeededRandom(1)) shouldBe 42L
    }
}
