// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.quill.core.Severity
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class MannaDiagnosticsTest {
    @Test
    @Tag("MN-REF-001")
    fun `an unknown loot reference is reported at its key`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(
            root,
            "drops/test.yml",
            """
            config-version: 1
            name: Test cargo
            loot: missing
            locations: {provider: caller}
            """,
        )

        val diagnostic = compileRoot(root).single("MN-REF-001")

        diagnostic.severity shouldBe Severity.ERROR
        diagnostic.pos.file shouldBe "drops/test.yml"
        diagnostic.pos.line shouldBe 3
        diagnostic.message shouldBe "the loot 'missing' does not exist"
    }

    @Test
    @Tag("MN-COND-001")
    @Tag("R-COND-02")
    fun `a name of the drop context in a spawn condition is reported, and each context accepts its own`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(
            root,
            "drops/test.yml",
            """
            config-version: 1
            name: Test cargo
            conditions:
              - "phase == 'open'"
              - "biome == 'minecraft:plains' && players_near(32) > 0 && weather == 'rain'"
            despawn:
              - when: "loot_left == 0 && online < 2"
            loot:
              rolls: 1
              pools:
                - when: "opener == 'x'"
                  entries:
                    - item: minecraft:dirt
                      when: "nearby > 1"
            locations: {provider: caller}
            """,
        )
        write(
            root,
            "loot/extra.yml",
            """
            config-version: 1
            rolls: 1
            pools:
              - entries:
                  - item: minecraft:dirt
                    when: "unknown_name > 1"
            """,
        )

        val diagnostics = compileRoot(root).all("MN-COND-001")

        diagnostics.map { it.pos.file to it.pos.line } shouldBe listOf("drops/test.yml" to 4, "loot/extra.yml" to 6)
    }

    @Test
    @Tag("MN-REF-002")
    fun `nested loot that references itself in a cycle is reported`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(
            root,
            "loot/a.yml",
            """
            config-version: 1
            rolls: 1
            pools:
              - entries:
                  - loot: b
            """,
        )
        write(
            root,
            "loot/b.yml",
            """
            config-version: 1
            rolls: 1
            pools:
              - entries:
                  - loot: a
            """,
        )

        val diagnostics = compileRoot(root).all("MN-REF-002")

        diagnostics.shouldNotBeEmpty()
        diagnostics.forEach { it.severity shouldBe Severity.ERROR }
        diagnostics.forEach { it.message.contains("already in the chain") shouldBe true }
    }

    @Test
    @Tag("MN-SCH-001")
    fun `a schedule needs exactly one of every and cron`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(
            root,
            "schedules/none.yml",
            """
            config-version: 1
            pick: {test: 1}
            """,
        )
        write(
            root,
            "schedules/both.yml",
            """
            config-version: 1
            every: 1h
            cron: "0 0 * * *"
            pick: {test: 1}
            """,
        )

        val diagnostics = compileRoot(root).all("MN-SCH-001")

        diagnostics.map { it.message } shouldBe
            listOf("a schedule has both every and cron", "a schedule has neither every nor cron")
        diagnostics.forEach { it.pos.line shouldBe 1 }
    }

    @Test
    @Tag("MN-SCH-002")
    fun `all pick weights of zero are warned about`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(root, "schedules/zero.yml", "config-version: 1\nevery: 1h\npick: {a: 0, b: 0}")

        val diagnostic = compileRoot(root).single("MN-SCH-002")

        diagnostic.severity shouldBe Severity.WARNING
        diagnostic.pos.file shouldBe "schedules/zero.yml"
    }

    @Test
    @Tag("MN-LOOT-001")
    fun `a table without entries is an error`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(
            root,
            "loot/empty.yml",
            """
            config-version: 1
            rolls: 1
            pools:
              - entries: []
            """,
        )

        val diagnostic = compileRoot(root).single("MN-LOOT-001")

        diagnostic.pos.file shouldBe "loot/empty.yml"
        diagnostic.severity shouldBe Severity.ERROR
    }

    @Test
    @Tag("MN-LOOT-004")
    fun `an entry with none or several sources is warned about`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(
            root,
            "loot/sources.yml",
            """
            config-version: 1
            rolls: 1
            pools:
              - entries:
                  - {}
                  - item: minecraft:dirt
                    bytes: "AAAA"
            """,
        )

        val diagnostics = compileRoot(root).all("MN-LOOT-004")

        diagnostics.size shouldBe 2
        diagnostics.forEach { it.severity shouldBe Severity.WARNING }
        diagnostics.map { it.message } shouldBe
            listOf(
                "a loot entry names none sources instead of exactly one",
                "a loot entry names 2 sources instead of exactly one",
            )
    }

    @Test
    @Tag("MN-CAR-001")
    fun `a carrier height outside the world is an error`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        writeDrop(root, DEFAULT_DROP + "\ncarrier: {from_height: 400}")

        val diagnostic = compileRoot(root).single("MN-CAR-001")

        diagnostic.message shouldBe "from_height is above the world"
        diagnostic.pos.file shouldBe "drops/test.yml"
    }

    @Test
    @Tag("MN-CAR-001")
    fun `a non-positive carrier height is an error`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        writeDrop(root, DEFAULT_DROP + "\ncarrier: {from_height: 0}")

        compileRoot(root).single("MN-CAR-001").message shouldBe "from_height must be positive"
    }

    @Test
    @Tag("MN-DSC-001")
    fun `a Discord template with an unknown or missing webhook is an error`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(root, "notify/unknown.yml", "config-version: 1\ntype: discord_embed\nwebhook: nowhere")
        write(root, "notify/missing.yml", "config-version: 1\ntype: discord_embed")

        val diagnostics = compileRoot(root).all("MN-DSC-001")

        diagnostics.map { it.message } shouldBe
            listOf("a Discord template has no webhook", "the webhook 'nowhere' is not declared in config.yml")
        diagnostics.forEach { it.pos.file.startsWith("notify/") shouldBe true }
    }

    @Test
    @Tag("MN-LOC-002")
    fun `a world of the server is checked in files and inline providers`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG)
        write(root, "locations/file.yml", "config-version: 1\nprovider: pool\nworlds: [nether]")
        writeDrop(
            root,
            DEFAULT_DROP.replace(
                "locations:\n  provider: caller",
                "locations:\n  provider: caller\n  worlds: [nether]",
            ),
        )

        val diagnostics = compileRoot(root).all("MN-LOC-002")

        diagnostics.size shouldBe 2
        diagnostics.forEach { it.message shouldBe "the world 'nether' does not exist" }
        diagnostics.map { it.pos.file }.sorted() shouldBe listOf("drops/test.yml", "locations/file.yml")
    }

    @Test
    @Tag("MN-REF-001")
    fun `the anomaly template of the config is checked`(
        @TempDir root: Path,
    ) {
        write(root, "config.yml", TEST_CONFIG + "\ndefaults: {anomaly_notify: nowhere}")

        val diagnostic = compileRoot(root).single("MN-REF-001")

        diagnostic.pos.file shouldBe "config.yml"
        diagnostic.message shouldBe "the notify 'nowhere' does not exist"
    }

    private fun MannaCompileResult.all(id: String) = diagnostics.filter { it.code.id == id }

    private fun MannaCompileResult.single(id: String) = all(id).single().also { it.code.id shouldBe id }
}
