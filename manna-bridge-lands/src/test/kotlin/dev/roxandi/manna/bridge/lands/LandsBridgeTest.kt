// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.lands

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.ProtectionProvider
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import me.angeschossen.lands.api.LandsIntegration
import org.bukkit.Location
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-BRG-04")
class LandsBridgeTest {
    @Test
    fun `only locations outside a land area allow spawning`() {
        val service = mockk<MannaService>()
        val provider = slot<ProtectionProvider>()
        every { service.registerProtectionProvider(capture(provider)) } returns Unit
        val lands = mockk<LandsIntegration>()
        val at = mockk<Location>()
        every { lands.getArea(at) } returns mockk() andThen null

        LandsBridge(service, lands).enable()
        provider.captured.canSpawn(at) shouldBe false
        provider.captured.canSpawn(at) shouldBe true
        provider.captured.canOpen(at) shouldBe true
    }
}
