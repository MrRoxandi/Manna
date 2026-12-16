// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.CarrierKind
import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.manna.engine.domain.NotifyType
import dev.roxandi.manna.engine.domain.OpeningMode
import dev.roxandi.manna.engine.domain.PickWeight
import dev.roxandi.manna.engine.domain.RevealClock
import dev.roxandi.manna.engine.domain.RevealMode
import dev.roxandi.manna.engine.domain.RevealOrder
import dev.roxandi.quill.core.Severity
import dev.roxandi.quill.core.value.QDuration
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Duration

class MannaContentTest {
    @Test
    @Tag("R-CFG-10")
    fun `the examples compile into domain objects`() {
        val snapshot = checkNotNull(compileExamples().snapshot)

        snapshot.config.maxActive shouldBe 100
        snapshot.config.softLimit shouldBe Duration.ofMillis(30)
        snapshot.config.anomaly.fast shouldBe Duration.ofMillis(180)
        snapshot.config.discord.webhooks
            .getValue("events")
            .reveal() shouldBe "https://example.com/events"

        val legendary = snapshot.drops.getValue("legendary")
        legendary.tier shouldBe "legendary"
        legendary.reveal.id shouldBe "tense"
        legendary.loot.id shouldBe "legendary"
        legendary.loot.rolls shouldBe 6..9
        legendary.loot.pools.size shouldBe 3
        legendary.phases.landed.lock shouldBe QDuration.ofMillis(90_000)
        legendary.phases.opening.mode shouldBe OpeningMode.HOLD
        legendary.phases.opening.contest shouldBe "pause"
        legendary.container.takeLimit.perPlayer shouldBe 4
        legendary.carrier.type shouldBe CarrierKind.SKY_FALL
        legendary.carrier.parachute shouldNotBe null
        legendary.carrier.beam!!.whilePhases shouldContain "revealing"
        legendary.despawn.mapNotNull { it.whenCondition }.shouldBeEmpty()

        val tense = snapshot.reveals.getValue("tense")
        tense.mode shouldBe RevealMode.STEPWISE
        tense.order shouldBe RevealOrder.RARITY_ASC
        tense.clock shouldBe RevealClock.WHILE_VIEWED
        tense.firstDelay shouldBe Interval.Fixed(QDuration.ofMillis(3_000))
        tense.waves.map { it.rest } shouldBe listOf(false, false, true)
        tense.waves.map { it.pause } shouldBe listOf(null, QDuration.ofMillis(15_000), null)
        tense.sounds?.each shouldNotBe null
        tense.placeholders shouldBe "gray_pane"

        val evening = snapshot.schedules.getValue("evening")
        evening.every shouldBe
            Interval.Between(QDuration.ofMillis(2_400_000), QDuration.ofMillis(4_200_000))
        evening.pick.getValue("common") shouldBe PickWeight.Fixed(50.0)
        evening.pick.getValue("storm") shouldBe PickWeight.Formula("=weather('world') == 'thunder' ? 40 : 0")
        evening.onFail shouldBe "retry(5m, 3)"
        snapshot.schedules.getValue("friday").cron shouldNotBe null
        snapshot.schedules.getValue("friday").priority shouldBe 10

        val flare = snapshot.flares.getValue("signal_flare")
        flare.drop.id shouldBe "rare"
        flare.locations.provider shouldBe "caller"
        flare.cooldown shouldBe QDuration.ofMillis(1_800_000)
        snapshot.notify.getValue("drop_live").type shouldBe NotifyType.DISCORD_EMBED
        snapshot.locations.getValue("wilds").radius shouldBe 3000
        snapshot.locations.getValue("wilds").requireSky shouldBe true
        val storm = snapshot.drops.getValue("storm")
        storm.carrier.type shouldBe CarrierKind.APPEAR
        storm.conditions shouldBe listOf("weather == 'thunder'")
        storm.despawn.mapNotNull { it.whenCondition }.shouldBeEmpty()
        storm.carrier.hologram?.text shouldBe "{drop.name}<reset><newline>{phase.hint}"
    }

    @Test
    @Tag("R-CFG-10")
    fun `a reveal written in place is compiled and its id is null`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        writeDrop(
            root,
            DEFAULT_DROP + "\nreveal: {mode: instant, first_delay: 0.5s, waves: [{count: rest}]}",
        )

        val reveal = checkNotNull(compileRoot(root).snapshot).drops.getValue("test").reveal

        reveal.id shouldBe null
        reveal.mode shouldBe RevealMode.INSTANT
        reveal.firstDelay shouldBe Interval.Fixed(QDuration.ofMillis(500))
    }

    @Test
    @Tag("R-CFG-10")
    fun `a drop without a reveal gets the built-in steady plan`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        writeDrop(root)

        val reveal = checkNotNull(compileRoot(root).snapshot).drops.getValue("test").reveal

        reveal.id shouldBe null
        reveal.interval shouldBe Interval.Between(QDuration.ofMillis(1_000), QDuration.ofMillis(2_000))
        reveal.firstDelay shouldBe null
        reveal.placeholders shouldBe "none"
    }

    @Test
    @Tag("R-CFG-10")
    fun `an env value is substituted and masked`(
        @TempDir root: Path,
    ) {
        write(
            root,
            "config.yml",
            """
            config-version: 1
            storage: {password: "env:HOOK"}
            discord:
              webhooks: {events: "env:HOOK", staff: "env:ABSENT"}
            """,
        )

        val snapshot = checkNotNull(compileRoot(root).snapshot)
        val config = snapshot.config

        config.discord.webhooks
            .getValue("events")
            .reveal() shouldBe "https://example.com/hook"
        config.discord.webhooks
            .getValue("staff")
            .reveal() shouldBe ""
        config.discord.webhooks
            .getValue("events")
            .toString() shouldBe "***"
        config.toString() shouldNotContain "https://example.com/hook"
        checkNotNull(config.storage.password).reveal() shouldBe "https://example.com/hook"
        snapshot.toString() shouldNotContain "https://example.com/hook"
        MannaJson.document(snapshot) shouldNotContain "https://example.com/hook"
    }

    @Test
    @Tag("R-CFG-10")
    fun `a content root without config uses the defaults of the document`(
        @TempDir root: Path,
    ) {
        writeDrop(root)

        val snapshot = checkNotNull(compileRoot(root).snapshot)
        val config = snapshot.config

        config shouldBe
            dev.roxandi.manna.engine.domain.MannaConfig
                .defaults()
    }

    @Test
    @Tag("R-CFG-11")
    fun `a config that is not a map is an error`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", "- one\n- two")

        val result = compileRoot(root)

        result.snapshot shouldBe null
        result.diagnostics.single().message shouldBe "a config file must be a map of keys"
        result.diagnostics.single().severity shouldBe Severity.ERROR
    }

    @Test
    @Tag("R-LOC-05")
    fun `both player select modes compile from a provider file`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        writeDrop(root)
        write(
            root,
            "locations/nearest.yml",
            """
            config-version: 1
            provider: near_player
            worlds: [world]
            select: most_players_around
            permission: manna.flare
            """,
        )
        write(
            root,
            "locations/farthest.yml",
            """
            config-version: 1
            provider: near_player
            worlds: [world]
            select: fewest_recent_drops
            """,
        )

        val result = compileRoot(root)
        val snapshot = checkNotNull(result.snapshot) { result.diagnostics.joinToString() }

        snapshot.locations.getValue("nearest").select shouldBe "most_players_around"
        snapshot.locations.getValue("nearest").permission shouldBe "manna.flare"
        snapshot.locations.getValue("farthest").select shouldBe "fewest_recent_drops"
    }

    @Test
    @Tag("R-VAL-02")
    fun `a millisecond value must name its unit`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG + "\nperf: {soft-limit: 30}")
        writeDrop(root)

        val result = compileRoot(root)

        result.snapshot shouldBe null
        result.diagnostics.any { it.code.id == "QL-CFG-021" && it.pos.file == "config.yml" } shouldBe true
    }
}
