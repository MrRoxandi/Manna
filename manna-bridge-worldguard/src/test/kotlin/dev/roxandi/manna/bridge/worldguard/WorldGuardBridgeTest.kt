// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.worldguard

import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.internal.platform.WorldGuardPlatform
import com.sk89q.worldguard.protection.ApplicableRegionSet
import com.sk89q.worldguard.protection.flags.Flags
import com.sk89q.worldguard.protection.flags.StateFlag
import com.sk89q.worldguard.protection.flags.registry.FlagConflictException
import com.sk89q.worldguard.protection.flags.registry.FlagRegistry
import com.sk89q.worldguard.protection.managers.RegionManager
import com.sk89q.worldguard.protection.regions.ProtectedRegion
import com.sk89q.worldguard.protection.regions.RegionContainer
import com.sk89q.worldguard.protection.regions.RegionQuery
import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.MannaService
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import org.bukkit.Location
import org.bukkit.World
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-BRG-02")
class WorldGuardBridgeTest {
    private val registry = mockk<FlagRegistry>(relaxed = true)
    private val query = mockk<RegionQuery>()
    private val manager = mockk<RegionManager>(relaxed = true)
    private val container =
        mockk<RegionContainer> {
            every { createQuery() } returns query
            every { get(any<com.sk89q.worldedit.world.World>()) } returns manager
            every { loaded } returns listOf(manager)
        }
    private val world = mockk<World>()
    private val adapt = Adapt({ mockk(relaxed = true) }, { mockk(relaxed = true) })
    private val protection = WorldGuardProtection(adapt)
    private val regions = WorldGuardRegions(adapt)
    private val at = mockk<Location> { every { this@mockk.world } returns this@WorldGuardBridgeTest.world }

    @BeforeEach
    fun setUp() {
        mockkStatic(WorldGuard::class)
        val platform = mockk<WorldGuardPlatform>(relaxed = true) { every { regionContainer } returns container }
        val guard =
            mockk<WorldGuard> {
                every { flagRegistry } returns registry
                every { this@mockk.platform } returns platform
            }
        every { WorldGuard.getInstance() } returns guard
        every { at.blockX } returns 10
        every { at.blockY } returns 64
        every { at.blockZ } returns 20
    }

    @AfterEach
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `the flags are registered and a conflict is reported`() {
        MannaFlags.register() shouldBe null
        verify { registry.register(MannaFlags.SPAWN) }
        verify { registry.register(MannaFlags.OPEN) }

        every { registry.register(MannaFlags.OPEN) } throws FlagConflictException("taken")
        (MannaFlags.register() != null) shouldBe true
    }

    @Test
    fun `the spawn and open flags forbid only when set to deny`() {
        every { query.queryState(any(), null, MannaFlags.SPAWN) } returns StateFlag.State.DENY
        every { query.queryState(any(), null, MannaFlags.OPEN) } returns null

        protection.canSpawn(at) shouldBe false
        protection.canOpen(at) shouldBe true
        every { query.queryState(any(), null, MannaFlags.SPAWN) } returns StateFlag.State.ALLOW
        protection.canSpawn(at) shouldBe true
    }

    @Test
    fun `region_flag reads a state flag by name and knows nothing of other flags`() {
        every { registry.get("pvp") } returns Flags.PVP
        every { registry.get("greeting") } returns Flags.ALLOWED_CMDS
        every { registry.get("nothing") } returns null
        every { query.queryState(any(), null, Flags.PVP) } returns StateFlag.State.DENY

        protection.regionFlag(at, "pvp") shouldBe false
        protection.regionFlag(at, "greeting") shouldBe null
        protection.regionFlag(at, "nothing") shouldBe null
    }

    @Test
    fun `in_region looks the regions of the point up by id`() {
        val spawn = mockk<ProtectedRegion> { every { id } returns "Spawn" }
        val set = mockk<ApplicableRegionSet> { every { regions } returns setOf(spawn) }
        every { query.getApplicableRegions(any()) } returns set

        protection.inRegion(at, "spawn") shouldBe true
        protection.inRegion(at, "market") shouldBe false
    }

    @Test
    fun `a region is made around the drop with the flags that parse, and removed`() {
        every { registry.get("pvp") } returns Flags.PVP
        every { registry.get("nothing") } returns null
        val added = slot<ProtectedRegion>()
        every { manager.addRegion(capture(added)) } returns Unit

        regions.create(
            DropId("Common-1"),
            at,
            8,
            6,
            mapOf("pvp" to "deny", "nothing" to "x", "pvp2" to "y"),
        ) shouldBe
            true

        added.captured.id shouldBe "manna_common-1"
        added.captured.minimumPoint.y() shouldBe 58
        added.captured.maximumPoint.x() shouldBe 18
        added.captured.getFlag(Flags.PVP) shouldBe StateFlag.State.DENY
        regions.create(DropId("d"), at, 3) shouldBe true
        regions.remove(DropId("Common-1"))
        verify { manager.removeRegion("manna_common-1") }
    }

    @Test
    fun `a bad flag value is skipped and a missing world or manager means no region`() {
        every { registry.get("pvp") } returns Flags.PVP

        regions.create(DropId("d"), at, 4, 4, mapOf("pvp" to "maybe")) shouldBe true
        every { container.get(any<com.sk89q.worldedit.world.World>()) } returns null
        regions.create(DropId("d"), at, 4, 4, emptyMap()) shouldBe false
        every { at.world } returns null
        regions.create(DropId("d"), at, 4, 4, emptyMap()) shouldBe false
    }

    @Test
    fun `retain removes the regions of manna that belong to no live drop`() {
        every { manager.regions } returns
            mapOf("manna_a" to mockk<ProtectedRegion>(), "manna_b" to mockk(), "spawn" to mockk())

        regions.retain(setOf(DropId("a")))

        verify(exactly = 1) { manager.removeRegion("manna_b") }
        verify(exactly = 0) { manager.removeRegion("manna_a") }
        verify(exactly = 0) { manager.removeRegion("spawn") }
    }

    @Test
    fun `enable registers the provider and the region service`() {
        val service = mockk<MannaService>(relaxed = true)

        WorldGuardBridge(service).enable()

        verify { service.registerProtectionProvider(any<WorldGuardProtection>()) }
        verify { service.registerRegionService(any<WorldGuardRegions>()) }
    }
}
