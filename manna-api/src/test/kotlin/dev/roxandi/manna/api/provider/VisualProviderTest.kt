// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import dev.roxandi.manna.api.DropId
import io.kotest.matchers.shouldBe
import org.bukkit.Location
import org.junit.jupiter.api.Test

class VisualProviderTest {
    @Test
    fun `a provider of a model that stays put needs no move`() {
        val provider =
            object : VisualProvider {
                override fun spawn(
                    dropId: DropId,
                    location: Location,
                    model: String,
                ) = true

                override fun animate(
                    dropId: DropId,
                    animation: String,
                ) = false

                override fun remove(dropId: DropId) = Unit
            }
        val at = Location(null, 0.0, 0.0, 0.0)

        provider.spawn(DropId("d"), at, "crate") shouldBe true
        provider.move(DropId("d"), at)
    }
}
