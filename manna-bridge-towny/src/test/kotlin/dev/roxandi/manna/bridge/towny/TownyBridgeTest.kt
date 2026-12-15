// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.towny

import com.palmergames.bukkit.towny.TownyAPI
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.ProtectionProvider
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.bukkit.Location
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-BRG-04")
class TownyBridgeTest {
    @Test
    fun `only wilderness allows spawning`() {
        val service = mockk<MannaService>()
        val provider = slot<ProtectionProvider>()
        every { service.registerProtectionProvider(capture(provider)) } returns Unit
        val towny = mockk<TownyAPI>()
        val at = mockk<Location>()
        every { towny.isWilderness(at) } returns false andThen true

        TownyBridge(service, towny).enable()
        provider.captured.canSpawn(at) shouldBe false
        provider.captured.canSpawn(at) shouldBe true
        provider.captured.canOpen(at) shouldBe true
    }
}
