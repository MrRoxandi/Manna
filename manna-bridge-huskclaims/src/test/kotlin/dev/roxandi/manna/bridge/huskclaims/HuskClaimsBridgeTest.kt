// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.huskclaims

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.ProtectionProvider
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import net.william278.huskclaims.api.BukkitHuskClaimsAPI
import net.william278.huskclaims.position.Position
import org.bukkit.Location
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.Optional

@Tag("R-BRG-04")
class HuskClaimsBridgeTest {
    @Test
    fun `the claim at the converted position determines spawn permission`() {
        val service = mockk<MannaService>()
        val provider = slot<ProtectionProvider>()
        every { service.registerProtectionProvider(capture(provider)) } returns Unit
        val api = mockk<BukkitHuskClaimsAPI>()
        val at = mockk<Location>()
        val position = mockk<Position>()
        every { api.getPosition(at) } returns position
        every { api.getClaimAt(position) } returns Optional.of(mockk()) andThen Optional.empty()

        HuskClaimsBridge(service, api).enable()
        provider.captured.canSpawn(at) shouldBe false
        provider.captured.canSpawn(at) shouldBe true
        provider.captured.canOpen(at) shouldBe true
    }
}
