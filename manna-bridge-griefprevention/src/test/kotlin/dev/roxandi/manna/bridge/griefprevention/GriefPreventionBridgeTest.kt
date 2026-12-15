// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.griefprevention

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.ProtectionProvider
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import me.ryanhamshire.GriefPrevention.DataStore
import org.bukkit.Location
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-BRG-04")
class GriefPreventionBridgeTest {
    @Test
    fun `claims are checked at the supplied height without a cached claim`() {
        val service = mockk<MannaService>()
        val provider = slot<ProtectionProvider>()
        every { service.registerProtectionProvider(capture(provider)) } returns Unit
        val store = mockk<DataStore>()
        val at = mockk<Location>()
        every { store.getClaimAt(at, false, null) } returns mockk() andThen null

        GriefPreventionBridge(service, store).enable()
        provider.captured.canSpawn(at) shouldBe false
        provider.captured.canSpawn(at) shouldBe true
        provider.captured.canOpen(at) shouldBe true
    }
}
