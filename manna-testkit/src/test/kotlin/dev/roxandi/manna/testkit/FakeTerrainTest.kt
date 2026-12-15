// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.testkit

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class FakeTerrainTest {
    @Test
    fun `returns the configured height and biome`() {
        val terrain =
            FakeTerrain()
                .setHeight(10, -20, 70)
                .setBiome(10, -20, "minecraft:plains")

        terrain.height(10, -20) shouldBe 70
        terrain.biome(10, -20) shouldBe "minecraft:plains"
    }

    @Test
    fun `an unconfigured column has no height or biome`() {
        val terrain = FakeTerrain()

        terrain.height(0, 0).shouldBeNull()
        terrain.biome(0, 0).shouldBeNull()
    }
}
