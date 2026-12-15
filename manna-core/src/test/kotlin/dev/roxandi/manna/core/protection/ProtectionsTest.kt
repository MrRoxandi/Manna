// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.protection

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.provider.ProtectionProvider
import dev.roxandi.manna.api.provider.RegionService
import dev.roxandi.manna.claims.ClaimProtection
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.bukkit.Location
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-BRG-02")
@Tag("R-BRG-04")
class ProtectionsTest {
    private val at = mockk<Location>()

    private fun provider(
        spawn: Boolean = true,
        open: Boolean = true,
        known: Boolean? = null,
        region: String? = null,
    ) = object : ProtectionProvider {
        override fun canSpawn(location: Location) = spawn

        override fun canOpen(location: Location) = open

        override fun regionFlag(
            location: Location,
            flag: String,
        ) = if (flag == "known") known else null

        override fun inRegion(
            location: Location,
            id: String,
        ) = id == region
    }

    @Test
    fun `a region denial is not a claim and ignoring claims never bypasses it`() {
        val protections = Protections()
        protections.register(ClaimProtection { false })
        protections.register(provider(spawn = false))
        protections.claimed(at) shouldBe false
        protections.canSpawn(at, avoidClaims = false) shouldBe false
        protections.register(ClaimProtection { true })
        protections.claimed(at) shouldBe true
        protections.canOpen(at) shouldBe true
    }

    @Test
    fun `without a bridge everything is allowed and nothing is known`() {
        val none = Protections()

        none.canSpawn(at) shouldBe true
        none.canOpen(at) shouldBe true
        none.regionFlag(at, "known") shouldBe null
        none.inRegion(at, "spawn") shouldBe false
        none.createRegion(DropId("d"), at, 4, 4, emptyMap()) shouldBe false
        none.removeRegion(DropId("d"))
        none.retain(emptySet())
    }

    @Test
    fun `every provider must allow, the first that knows a flag answers and any may hold the region`() {
        val protections = Protections()
        protections.register(provider(known = true, region = "spawn"))
        protections.register(provider(spawn = false, known = false))

        protections.canSpawn(at) shouldBe false
        protections.canOpen(at) shouldBe true
        protections.regionFlag(at, "known") shouldBe true
        protections.regionFlag(at, "other") shouldBe null
        protections.inRegion(at, "spawn") shouldBe true
        protections.inRegion(at, "elsewhere") shouldBe false
    }

    @Test
    fun `the region service creates, removes and keeps the regions of the live drops`() {
        val calls = mutableListOf<String>()
        val protections = Protections()
        protections.register(
            object : RegionService {
                override fun create(
                    dropId: DropId,
                    location: Location,
                    radius: Int,
                ) = false

                override fun create(
                    dropId: DropId,
                    location: Location,
                    radius: Int,
                    height: Int,
                    flags: Map<String, String>,
                ): Boolean {
                    calls += "create ${dropId.value} $radius $height $flags"
                    return true
                }

                override fun remove(dropId: DropId) {
                    calls += "remove ${dropId.value}"
                }

                override fun retain(active: Set<DropId>) {
                    calls += "retain ${active.map { it.value }}"
                }
            },
        )

        protections.createRegion(DropId("d"), at, 8, 6, mapOf("pvp" to "deny")) shouldBe true
        protections.removeRegion(DropId("d"))
        protections.retain(setOf(DropId("e")))
        calls shouldBe listOf("create d 8 6 {pvp=deny}", "remove d", "retain [e]")
    }
}
