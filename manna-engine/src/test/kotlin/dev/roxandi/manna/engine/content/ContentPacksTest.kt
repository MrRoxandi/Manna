// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createParentDirectories

@Tag("R-CFG-03")
class ContentPacksTest {
    @TempDir
    lateinit var root: Path

    private fun winter() {
        write(root, "config.yml", TEST_CONFIG)
        write(root, "locations/wilds.yml", "config-version: 1\nprovider: caller")
        listOf("pack.yml", "drops/frost.yml", "loot/frost.yml").forEach {
            val path = "packs/winter/$it"
            Path.of("../examples").resolve(path).copyTo(root.resolve(path).createParentDirectories())
        }
    }

    @Test
    fun `missing required bridge is reported at the pack manifest`() {
        winter()
        val result = compileRoot(root)
        result.snapshot shouldBe null
        result.diagnostics
            .single { it.code.id == "QL-CFG-040" }
            .pos.file shouldBe "packs/winter/pack.yml"
    }

    @Test
    fun `missing local and root references keep the original file and id`() {
        write(root, "config.yml", TEST_CONFIG)
        write(root, "packs/ice/pack.yml", "id: ice")
        write(root, "packs/ice/drops/test.yml", "name: Ice\nloot: missing\nlocations: {provider: caller}")
        val result = compileRoot(root)
        result.hasErrors() shouldBe true
        val error = result.diagnostics.single { it.code.id == "MN-REF-001" }
        error.pos.file shouldBe "packs/ice/drops/test.yml"
        error.message shouldBe "the loot 'missing' does not exist"
    }

    @Test
    fun `a nested location source resolves the pack biome filter`() {
        write(root, "config.yml", TEST_CONFIG)
        write(root, "packs/ice/pack.yml", "id: ice")
        write(root, "packs/ice/drops/test.yml", DEFAULT_DROP)
        write(root, "packs/ice/locations/base.yml", "provider: random_area\nworlds: []\nbiomes: [snowy_plains]")
        write(root, "packs/ice/locations/stock.yml", "provider: pregenerated\nsource: base")
        val snapshot = snapshotOf(compileRoot(root))
        val source = checkNotNull(snapshot.locations.getValue("ice:stock").source)
        source.id shouldBe "ice:base"
        source.worlds shouldBe listOf("world")
        source.biomes shouldBe listOf("snowy_plains")
    }

    @Test
    @Tag("R-CFG-09")
    fun `winter resolves local loot before root and applies patches by priority`() {
        winter()
        write(root, "loot/frost.yml", "config-version: 1\nrolls: 1\npools: [{entries: [{item: minecraft:dirt}]}]")
        write(root, "packs/late/pack.yml", "priority: 20\nrequires: [winter]")
        write(root, "packs/early/pack.yml", "priority: 1\nrequires: [winter]")
        write(root, "packs/early/patches/winter/drops/frost.yml", "name: Early")
        write(root, "packs/late/patches/winter/drops/frost.yml", "name: Late")
        write(root, "packs/winter/schedules/daily.yml", "config-version: 1\nevery: 1h\npick: {frost: 1}")
        val environment = TEST_ENVIRONMENT.copy(dependencies = mapOf("RealisticSeasons" to "11.0"))
        val snapshot = snapshotOf(MannaContentCompiler(environment).compile(root))
        val frost = snapshot.drops.getValue("winter:frost")
        snapshot.packs.keys.toList() shouldBe listOf("early", "winter", "late")
        frost.name shouldBe "Late"
        frost.loot.id shouldBe "winter:frost"
        frost.locations.id shouldBe "wilds"
        snapshot.schedules
            .getValue("winter:daily")
            .pick.keys shouldBe setOf("winter:frost")
    }
}
