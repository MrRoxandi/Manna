// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.manna.engine.domain.RevealClock
import dev.roxandi.manna.engine.domain.RevealOrder
import dev.roxandi.manna.engine.domain.SlotOrder
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.testkit.GoldenFile
import dev.roxandi.quill.testkit.SeededRandom
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.nio.file.Paths
import dev.roxandi.manna.engine.domain.ContainerKind as DomainKind
import dev.roxandi.manna.engine.domain.DropContainer as DomainContainer
import dev.roxandi.manna.engine.domain.RevealMode as ConfigRevealMode
import dev.roxandi.manna.engine.domain.RevealPlan as DomainPlan
import dev.roxandi.manna.engine.domain.TakeLimit as DomainTakeLimit

/** The reveal plans of three fixed seeds (TESTING section 3, golden: "plans of revealing for a fixed seed"). */
class RevealGoldenTest {
    private val seeds = listOf(1L, 42L, 20_260_611L)

    @Test
    @Tag("R-REV-01")
    fun `a plan of three seeds is the golden file`() {
        val text = seeds.joinToString(separator = "\n") { seed -> "\n" + describe(seed) }.trimStart('\n')
        GoldenFile.assertMatches("reveal/plans.txt", text, dir = Paths.get("src/test/resources/golden"))
    }

    @Test
    @Tag("R-REV-01")
    fun `the same seed gives the same plan and another seed another one`() {
        val first = plan(7L, settings())
        plan(7L, settings()) shouldBe first
        withClue("a different seed must change a random plan") {
            plan(8L, settings()) shouldNotBe first
        }
        // `as_rolled` keeps the order of the loot whatever the seed is.
        val fixed =
            settings(order = RevealOrder.AS_ROLLED)
                .copy(slots = SlotOrder.SEQUENTIAL, interval = IntervalSpec.Fixed(1_000L))
        plan(7L, fixed) shouldBe plan(8L, fixed)
    }

    private fun describe(seed: Long): String {
        val plan = plan(seed, settings())
        val steps = plan.stepTicks()
        return buildString {
            appendLine("seed $seed")
            appendLine("  interval ${plan.pace?.intervalMillis} first ${plan.pace?.firstMillis}")
            appendLine("  slots ${plan.items.map { it.slot }}")
            appendLine("  order ${plan.items.map { it.lootIndex }}")
            appendLine("  rare ${plan.items.map { it.rarity }}")
            appendLine("  moments ${plan.fixedMoments(0L)}")
            appendLine("  pauses ${plan.openingPause} ${plan.pauses.toSortedMap()}")
            appendLine("  step ticks $steps")
        }
    }

    /** The loot of the legendary example: twenty records of every rarity, some of them in layers of a roll. */
    internal fun loot(): List<RevealLoot> {
        val rarities = listOf("common", "common", "uncommon", "rare", "epic", "legendary")
        return (0 until 20).map { index ->
            RevealLoot(
                index = index,
                layer = index % 3,
                rarity = rarities[index % rarities.size],
                amount = 1 + index % 4,
                name = "item$index",
            )
        }
    }

    internal fun settings(order: RevealOrder = RevealOrder.RANDOM): RevealSettings =
        RevealSettings(
            interval = IntervalSpec.Between(1_000L, 2_000L),
            order = order,
            rareLast = false,
            slots = SlotOrder.RANDOM,
        )

    private fun plan(
        seed: Long,
        settings: RevealSettings,
    ): RevealPlan = RevealPlanner(settings, SeededRandom(seed)).plan(loot())
}

/** The settings derived from compiled content (DSL section 5). */
class RevealSettingsTest {
    @Test
    @Tag("R-REV-02")
    fun `a compiled plan becomes settings in milliseconds inside its container`() {
        val reveal =
            DomainPlan(
                id = "tense",
                mode = ConfigRevealMode.STEPWISE,
                interval = Interval.Between(QDuration.ofMillis(1_000), QDuration.ofMillis(3_000)),
                firstDelay = Interval.Fixed(QDuration.ofMillis(3_000)),
                order = RevealOrder.RARITY_ASC,
                rareLast = true,
                slots = SlotOrder.SPREAD,
                placeholders = "gray_pane",
                waves =
                    listOf(
                        domainWave(count = 4),
                        domainWave(pause = QDuration.ofMillis(15_000)),
                        domainWave(rest = true),
                    ),
                clock = RevealClock.WHILE_VIEWED,
                nearRadius = 8,
                scale = "=1 + clamp(nearby - 1, 0, 6) * 0.1",
                announceRarities = listOf("epic", "legendary"),
                sounds = null,
                scatterSpread = null,
                personalShare = null,
            )
        val container =
            DomainContainer(
                type = DomainKind.VIRTUAL,
                rows = 1,
                title = "",
                takeClicks = listOf("left"),
                takeLimit =
                    DomainTakeLimit(
                        3,
                        java.time.Duration.ofMillis(150),
                        null,
                        java.time.Duration.ofMillis(120),
                    ),
            )

        val settings = RevealSettings.of(reveal, container)

        settings.slotsTotal shouldBe 9
        settings.slotRange shouldBe (0 until 9)
        settings.clock shouldBe RevealClock.WHILE_VIEWED
        settings.nearRadius shouldBe 8
        settings.scale shouldBe "1 + clamp(nearby - 1, 0, 6) * 0.1"
        settings.waves shouldContainExactly
            listOf(RevealWave(4), RevealWave(pause = 15_000L), RevealWave(rest = true))
        (settings.interval as IntervalSpec.Between) shouldBe IntervalSpec.Between(1_000L, 3_000L)
        (settings.firstDelay as IntervalSpec.Fixed).millis shouldBe 3_000L
    }

    @Test
    @Tag("R-REV-09")
    fun `the v0_4 modes are revealed stepwise until their runtime lands`() {
        val plan =
            DomainPlan(
                id = null,
                mode = ConfigRevealMode.PERSONAL,
                interval = Interval.Fixed(QDuration.ofMillis(1_000)),
                firstDelay = null,
                order = RevealOrder.RANDOM,
                rareLast = false,
                slots = SlotOrder.RANDOM,
                placeholders = "none",
                waves = emptyList(),
                clock = RevealClock.ALWAYS,
                nearRadius = 6,
                scale = "1",
                announceRarities = emptyList(),
                sounds = null,
                scatterSpread = 3,
                personalShare = 0.5,
            )
        val container =
            DomainContainer(
                type = DomainKind.VIRTUAL,
                rows = 3,
                title = "",
                takeClicks = listOf("left"),
                takeLimit =
                    DomainTakeLimit(
                        3,
                        java.time.Duration.ofMillis(150),
                        null,
                        java.time.Duration.ofMillis(120),
                    ),
            )

        RevealSettings.of(plan, container).mode shouldBe RevealMode.STEPWISE
        RevealSettings.of(plan.copy(mode = ConfigRevealMode.INSTANT), container).mode shouldBe
            RevealMode.INSTANT
    }
}

internal fun clock(): VirtualClock = VirtualClock(startMillis = 1_000_000L)

internal fun scale(
    formula: String,
    clock: VirtualClock = clock(),
): RevealScale = RevealScale(formula, clock, diagnostics = DiagnosticSink())

/** A wave of the compiled plan; its own name keeps the domain class apart from [RevealWave] of this package. */
private fun domainWave(
    count: Int? = null,
    rest: Boolean = false,
    pause: QDuration? = null,
): dev.roxandi.manna.engine.domain.RevealWave =
    dev.roxandi.manna.engine.domain
        .RevealWave(count, rest, pause)
