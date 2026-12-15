// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.guard

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.provider.MobProvider
import dev.roxandi.manna.api.registry.MobProviders
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.SnapshotCatalog
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.Intent
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.bukkit.Location
import org.bukkit.entity.Zombie
import org.bukkit.event.entity.EntityRemoveEvent
import org.bukkit.event.world.EntitiesLoadEvent
import org.bukkit.persistence.PersistentDataType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.world.WorldMock

@Tag("R-BRG-05")
class GuardsTest {
    private lateinit var server: ServerMock
    private lateinit var world: WorldMock
    private lateinit var guards: Guards
    private val providers = MobProviders()
    private val warnings = mutableListOf<String>()
    private val drops = mutableListOf<ActiveDrop>()

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        world = server.addSimpleWorld("world")
        guards = Guards(server, providers, { id -> drops.firstOrNull { it.id == id } }, warnings::add)
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun drop(despawn: Boolean = true): ActiveDrop {
        val catalog = SnapshotCatalog(EXAMPLES_COMPILED.snapshot!!, EXAMPLES_COMPILED.handlers)
        val common = EXAMPLES_COMPILED.snapshot!!.drops.getValue("common")
        val type: DropType =
            common.copy(
                phases =
                    common.phases.copy(
                        landed = common.phases.landed.copy(lockUntilGuardsDead = true, despawnGuards = despawn),
                    ),
            )
        return ActiveDrop(
            id = DropId("d"),
            type = type,
            context = catalog.context(type),
            typeHash = 0,
            point = DropPoint("world", 0.0, 64.0, 0.0),
            seed = 1,
            caller = "test",
            state = DropState("d", phase = DropPhase.LANDED),
        ).also { drops += it }
    }

    private fun spawn(
        mythic: String? = null,
        type: String? = "minecraft:zombie",
        count: Int = 2,
    ) = guards.spawn(DropId("d"), Location(world, 0.5, 64.5, 0.5), mythic, type, count, 4)

    private fun unlocked(): List<DropInput> {
        val inputs = mutableListOf<DropInput>()
        guards.sweep(drops, 5) { _, input -> inputs += input }
        return inputs
    }

    private fun zombies() = world.entities.filterIsInstance<Zombie>()

    @Test
    fun `the lock waits while one guard lives`() {
        drop()
        world.loadChunk(0, 0)
        spawn()
        guards.alive(DropId("d")) shouldBe 2
        unlocked().shouldBeEmpty()

        val (first, second) = zombies()
        guards.onRemove(EntityRemoveEvent(first, EntityRemoveEvent.Cause.DEATH))
        guards.onRemove(EntityRemoveEvent(second, EntityRemoveEvent.Cause.UNLOAD))
        unlocked().shouldBeEmpty()
        guards.onRemove(EntityRemoveEvent(second, EntityRemoveEvent.Cause.DEATH))

        unlocked() shouldBe listOf(DropInput.GuardsDead(5))
    }

    @Test
    fun `the guards go with their drop unless the type keeps them`() {
        val drop = drop()
        spawn()
        guards.apply(drop, listOf(Intent.SpawnCarrier))
        zombies() shouldHaveSize 2
        guards.apply(drop, listOf(Intent.Cleanup))
        zombies().filter { it.isValid }.shouldBeEmpty()

        drops.clear()
        val kept = drop(despawn = false)
        spawn(count = 1)
        guards.apply(kept, listOf(Intent.Cleanup))
        val left = zombies().single { it.isValid }
        left.persistentDataContainer.has(Guards.KEY, PersistentDataType.STRING) shouldBe false
    }

    @Test
    fun `tagged mobs are counted again when they load and those of a gone drop are removed`() {
        drop()
        spawn()
        val restarted = Guards(server, providers, { id -> drops.firstOrNull { it.id == id } }, warnings::add)
        restarted.onLoad(EntitiesLoadEvent(world.getChunkAt(0, 0), zombies()))
        restarted.alive(DropId("d")) shouldBe 2

        drops.clear()
        restarted.adopt(world.entities.toList())
        zombies().filter { it.isValid }.shouldBeEmpty()
    }

    @Test
    fun `a mythic mob comes from the provider and a missing bridge or mob is warned once`() {
        spawn(mythic = "guard")
        spawn(mythic = "guard")
        warnings shouldHaveSize 1

        providers.register(
            "mythicmobs",
            MobProvider { id, at -> if (id == "guard") at.world.spawn(at, Zombie::class.java) else null },
        )
        spawn(mythic = "guard", count = 3)
        guards.alive(DropId("d")) shouldBe 3

        spawn(mythic = "nothing")
        spawn(type = "minecraft:nothing")
        warnings shouldHaveSize 3
    }
}
