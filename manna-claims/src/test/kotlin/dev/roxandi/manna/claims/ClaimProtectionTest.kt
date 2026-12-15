// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.claims

import io.kotest.matchers.shouldBe
import org.bukkit.Location
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-BRG-04")
class ClaimProtectionTest {
    @Test
    fun `only spawning is restricted inside a claim`() {
        val protection = ClaimProtection { it.blockX < 0 }
        val point = Location(null, -0.5, 65.0, 0.0)
        protection.canSpawn(point) shouldBe false
        protection.canOpen(point) shouldBe true
        protection.canSpawn(point.add(1.0, 0.0, 0.0)) shouldBe true
    }
}
