// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.location

import dev.roxandi.manna.api.provider.ProtectionProvider
import dev.roxandi.manna.claims.ClaimProtection
import dev.roxandi.manna.core.protection.Protections
import dev.roxandi.manna.core.runtime.MannaScheduler
import io.kotest.matchers.shouldBe
import org.bukkit.Location
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.world.WorldMock

@Tag("R-LOC-02")
class PaperTerrainViewTest {
    private lateinit var server: ServerMock
    private lateinit var world: WorldMock
    private lateinit var scheduler: MannaScheduler

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        world = server.addSimpleWorld("world")
        scheduler = MannaScheduler(MockBukkit.createMockPlugin(), folia = false)
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    @Test
    @Tag("R-BRG-04")
    fun `claims are checked at the landing height and may be skipped`() {
        val protections = Protections()
        protections.register(ClaimProtection { it.blockY == 87 })
        val view = PaperTerrainView(server, scheduler, protections = protections)
        view.canSpawnAt("world", 1, 87, 2, true).get() shouldBe false
        view.canSpawnAt("world", 1, 88, 2, true).get() shouldBe true
        view.canSpawnAt("world", 1, 87, 2, false).get() shouldBe true
    }

    @Test
    @Tag("R-BRG-04")
    fun `a point that a protection bridge refuses is not allowed as a claim`() {
        val protections = Protections()
        val view = PaperTerrainView(server, scheduler, protections = protections)
        view.canSpawnAt("world", 0, 64, 0).get() shouldBe true

        protections.register(
            object : ProtectionProvider {
                override fun canSpawn(location: Location) = location.blockX != 5

                override fun canOpen(location: Location) = true
            },
        )
        view.canSpawnAt("world", 0, 64, 0).get() shouldBe true
        view.canSpawnAt("world", 5, 64, 0).get() shouldBe false
        view.canSpawnAt("missing", 5, 64, 0).get() shouldBe true
    }

    @Test
    fun `a world must exist and be allowed, and a missing world fails its questions`() {
        val view = PaperTerrainView(server, scheduler, allowed = setOf("world"))
        server.addSimpleWorld("other")

        view.isWorldAllowed("world").get() shouldBe true
        view.isWorldAllowed("other").get() shouldBe false
        view.isWorldAllowed("missing").get() shouldBe false
        view.isInsideBorder("missing", 0, 0).get() shouldBe false
        view.isInsideBorder("world", 0, 0).get() shouldBe true
        view.distanceFromSpawn("missing", 3, 4).get() shouldBe 0.0
        view.skyHeight("missing") shouldBe 0
        view.surface("missing", 0, 0).isCompletedExceptionally shouldBe true
        view.blockAt("missing", 0, 0, 0).isCompletedExceptionally shouldBe true
        view.blockAt("world", 0, 0, 0).get() shouldBe
            world
                .getBlockAt(0, 0, 0)
                .type.key
                .toString()
        view.canSpawnAt("world", 0, 64, 0).get() shouldBe true
    }

    @Test
    @Tag("R-LOC-05")
    fun `players are counted around a column and offered by permission and world`() {
        val view = PaperTerrainView(server, scheduler)
        val steve = server.addPlayer("Steve").also { it.teleport(Location(world, 10.0, 64.0, 0.0)) }
        server.addPlayer("Alex").also { it.teleport(Location(world, 20.0, 64.0, 0.0)) }
        steve.addAttachment(MockBukkit.createMockPlugin("Perm"), "manna.target", true)

        view.playersAround("world", 0, 0, 15).get() shouldBe 1
        view.playersAround("missing", 0, 0, 15).get() shouldBe 0
        view
            .playersNear("world", null, emptyList())
            .get()
            .map { it.name }
            .toSet() shouldBe setOf("Steve", "Alex")
        view.playersNear("world", "manna.target", listOf("world")).get().map { it.name } shouldBe listOf("Steve")
        view.playersNear("world", null, listOf("nether")).get() shouldBe emptyList()
        view
            .playersNear("world", null, emptyList())
            .get()
            .first()
            .playersAround shouldBe 1
        val other = server.addSimpleWorld("other")
        server.addPlayer("Pat").teleport(Location(other, 10.0, 64.0, 0.0))
        server.addPlayer("Lee").teleport(Location(world, 100.0, 64.0, 0.0))
        view.playersNear("world", null, emptyList()).join().associate { it.name to it.playersAround } shouldBe
            mapOf("Steve" to 1, "Alex" to 1, "Pat" to 0, "Lee" to 0)
    }
}
