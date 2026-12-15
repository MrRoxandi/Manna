// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.CarrierKind
import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.manna.engine.domain.MannaConfig
import dev.roxandi.manna.engine.domain.OpeningMode
import dev.roxandi.quill.core.ListNode
import dev.roxandi.quill.core.value.QDuration
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.DayOfWeek
import java.time.Duration

class MannaVariantsTest {
    @Test
    fun `a negative flare price rejects the whole snapshot`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", "config-version: 1")
        writeDrop(root)
        write(
            root,
            "flares/test.yml",
            """
            config-version: 2
            item: minecraft:stick
            drop: test
            price: -1
            """,
        )
        val result = compileRoot(root)
        result.snapshot shouldBe null
        result.diagnostics.any { it.code == MannaDiagnosticCode.FLARE_PRICE } shouldBe true
    }

    @Test
    @Tag("R-CFG-10")
    fun `a bare config and a bare drop fall back to the defaults of the document`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", "config-version: 1")
        writeDrop(root)

        val snapshot = snapshotOf(compileRoot(root))

        snapshot.config.discord.webhooks.size shouldBe 0
        snapshot.config.discord.rateLimit.amount shouldBe 5.0
        val drop = snapshot.drops.getValue("test")
        drop.carrier.type shouldBe CarrierKind.SKY_FALL
        drop.carrier.fromHeight shouldBe 120
        drop.phases.announced shouldBe QDuration.ofMillis(120_000)
        drop.phases.opening.mode shouldBe OpeningMode.NONE
        drop.container.rows shouldBe 3
        drop.container.takeLimit.minReaction shouldBe Duration.ofMillis(120)
        drop.despawn.shouldBeEmpty()
        drop.limits.cooldown shouldBe QDuration.ZERO
        drop.reveal.placeholders shouldBe "none"
        drop.locations.provider shouldBe "caller"
        drop.locations.worlds shouldBe listOf("world")
    }

    @Test
    @Tag("R-CFG-10")
    fun `locations may nest a provider and a flare may omit its own`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        writeDrop(root)
        write(
            root,
            "locations/wilds.yml",
            """
            config-version: 1
            provider: pool
            source: {provider: caller}
            biomes: []
            """,
        )
        write(root, "locations/ref.yml", "config-version: 1\nprovider: pool\nsource: wilds")
        write(
            root,
            "flares/called.yml",
            """
            config-version: 2
            price: 2.5
            item: minecraft:firework_rocket
            drop: test
            announce: {area: 100}
            worlds: [world]
            """,
        )
        write(
            root,
            "flares/ref.yml",
            """
            config-version: 1
            item: minecraft:firework_rocket
            drop: test
            locations: ref
            """,
        )

        val snapshot = snapshotOf(compileRoot(root))

        snapshot.locations
            .getValue("wilds")
            .source
            ?.provider shouldBe "caller"
        snapshot.locations
            .getValue("ref")
            .source
            ?.provider shouldBe "pool"
        snapshot.locations.getValue("wilds").biomes shouldBe null
        val called = snapshot.flares.getValue("called")
        called.price shouldBe 2.5
        val ref = snapshot.flares.getValue("ref")
        ref.price shouldBe 0.0
        called.locations.provider shouldBe "caller"
        called.worlds shouldBe listOf("world")
        called.announce shouldNotBe null
        ref.locations.provider shouldBe "pool"
        ref.announce.enabled shouldBe true
        ref.worlds shouldBe null
    }

    @Test
    @Tag("R-CFG-10")
    fun `a reveal may take its interval from a distribution`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(
            root,
            "drops/test.yml",
            DEFAULT_DROP +
                "\n" +
                """
                reveal:
                  interval: "normal(1.0, 0.1)"
                  first_delay: 2s
                """.trimIndent(),
        )

        val reveal = snapshotOf(compileRoot(root)).drops.getValue("test").reveal

        (reveal.interval is Interval.Random) shouldBe true
        reveal.firstDelay shouldBe Interval.Fixed(QDuration.ofMillis(2_000))
    }

    @Test
    @Tag("R-CFG-10")
    fun `a schedule without a pick map is still compiled and warned about`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(
            root,
            "schedules/weekly.yml",
            """
            config-version: 1
            every: 1h
            days: [MON]
            windows: ["18:00-23:00"]
            pick: {}
            """,
        )

        val result = compileRoot(root)
        val schedule = checkNotNull(result.snapshot).schedules.getValue("weekly")

        schedule.days shouldBe listOf(DayOfWeek.MONDAY)
        schedule.windows
            .single()
            .toString()
            .shouldContain("18:00")
        schedule.pick.size shouldBe 0
        result.diagnostics.count { it.code.id == "MN-SCH-002" } shouldBe 1
    }

    @Test
    @Tag("R-CFG-10")
    fun `env substitution walks a list too`(
        @TempDir root: Path,
    ) {
        write(
            root,
            "config.yml",
            """
            config-version: 1
            constants:
              list: ["env:HOOK", plain]
            """,
        )
        writeDrop(root)

        val config = snapshotOf(compileRoot(root)).config

        val list = config.constants.getValue("list") as ListNode
        (list.items.first() as dev.roxandi.quill.core.ScalarNode).value shouldBe "https://example.com/hook"
    }

    @Test
    @Tag("R-CFG-11")
    fun `broken yaml of a category stops the compilation`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(root, "drops/broken.yml", "name: [unclosed")

        val result = compileRoot(root)

        result.snapshot shouldBe null
        result.hasErrors() shouldBe true
    }

    @Test
    @Tag("R-CFG-10")
    fun `an empty config file means the defaults`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", "")
        writeDrop(root)

        snapshotOf(compileRoot(root)).config shouldBe MannaConfig.defaults()
    }

    @Test
    @Tag("MN-LOC-002")
    fun `without known worlds and a world height neither check runs`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        writeDrop(root)
        write(root, "locations/elsewhere.yml", "config-version: 1\nprovider: pool\nworlds: [the_end]")

        val result =
            MannaContentCompiler(MannaEnvironment(variables = TEST_ENVIRONMENT.variables)).compile(root)

        result.diagnostics.forEach { diagnostic ->
            if (diagnostic.code.id == "MN-LOC-002" || diagnostic.code.id == "MN-CAR-001") {
                throw AssertionError("unexpected ${diagnostic.code.id}: ${diagnostic.message}")
            }
        }
        result.snapshot shouldNotBe null
    }

    @Test
    @Tag("MN-REF-001")
    fun `a location that references itself does not stop the compilation`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(root, "locations/a.yml", "config-version: 1\nprovider: pool\nsource: b")
        write(root, "locations/b.yml", "config-version: 1\nprovider: pool\nsource: a")

        val snapshot = snapshotOf(compileRoot(root))

        val a = snapshot.locations.getValue("a")
        a.source?.id shouldBe "b"
        a.source?.source shouldBe null
    }

    @Test
    @Tag("MN-LOC-002")
    fun `a world list of an empty server suggests world`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(root, "locations/elsewhere.yml", "config-version: 1\nprovider: pool\nworlds: [the_end]")

        val result =
            MannaContentCompiler(MannaEnvironment(knownWorlds = emptySet(), worldMaxHeight = null)).compile(root)

        val diagnostic = result.diagnostics.single { it.code.id == "MN-LOC-002" }
        diagnostic.hint shouldBe "list a world of the server, for example world"
    }
}
