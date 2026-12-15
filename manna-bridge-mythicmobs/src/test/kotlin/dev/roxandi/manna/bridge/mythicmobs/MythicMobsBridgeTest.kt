// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.mythicmobs

import dev.roxandi.manna.api.MannaService
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.lumine.mythic.api.exceptions.InvalidMobTypeException
import io.lumine.mythic.bukkit.BukkitAPIHelper
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.bukkit.Location
import org.bukkit.entity.Entity
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-BRG-05")
class MythicMobsBridgeTest {
    private val api = mockk<BukkitAPIHelper>()
    private val mobs = MythicMobs { api }
    private val at = Location(null, 1.0, 2.0, 3.0)

    @Test
    fun `a mob is spawned by its id and an unknown id gives nothing`() {
        val mob = mockk<Entity>()
        every { api.spawnMythicMob("guard", at) } returns mob
        every { api.spawnMythicMob("nothing", at) } throws InvalidMobTypeException("nothing")

        mobs.spawn("guard", at) shouldBe mob
        mobs.spawn("nothing", at).shouldBeNull()
    }

    @Test
    @Tag("R-BRG-01")
    fun `enable registers the provider under mythicmobs`() {
        val service = mockk<MannaService>(relaxed = true)

        MythicMobsBridge(service).enable()

        verify { service.mobProviders.register("mythicmobs", any()) }
    }
}
