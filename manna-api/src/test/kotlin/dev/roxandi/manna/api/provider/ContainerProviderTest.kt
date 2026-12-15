// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import io.kotest.matchers.shouldBe
import org.bukkit.Location
import org.junit.jupiter.api.Test

class ContainerProviderTest {
    @Test
    fun `a provider with one furniture ignores the id and needs no click listener`() {
        val provider =
            object : ContainerProvider {
                override fun place(
                    location: Location,
                    rows: Int,
                    title: String,
                ) = rows == 3 && title == "crate"

                override fun remove(location: Location) = false
            }
        val at = Location(null, 0.0, 0.0, 0.0)

        provider.place(at, "craftengine:ns:crate", 3, "crate") shouldBe true
        provider.onClick { _, _ -> }
    }
}
