// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.compass

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.TestPlayerDispatch
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.SnapshotCatalog
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.persistence.PersistentDataType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import org.mockbukkit.mockbukkit.world.WorldMock

class CompassesTest {
    private lateinit var server: ServerMock
    private lateinit var world: WorldMock
    private lateinit var alex: PlayerMock
    private val drops = mutableListOf<ActiveDrop>()
    private val host =
        object : CompassHost {
            override val drops get() = this@CompassesTest.drops

            override fun find(id: DropId) = drops.firstOrNull { it.id == id }

            override fun text(key: String): String? = null
        }

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        world = server.addSimpleWorld("world")
        alex =
            object : PlayerMock(server, "Alex") {
                override fun sendActionBar(message: net.kyori.adventure.text.Component) {
                    bars += message
                }
            }.also {
                server.addPlayer(it)
                it.teleport(Location(world, 0.0, 64.0, 0.0, 0f, 0f))
            }
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun drop(
        id: String,
        x: Double,
        z: Double,
        phase: DropPhase = DropPhase.LANDED,
    ): ActiveDrop {
        val type = EXAMPLES_COMPILED.snapshot!!.drops.getValue("common")
        return ActiveDrop(
            DropId(id),
            type,
            SnapshotCatalog(EXAMPLES_COMPILED.snapshot!!, emptyMap()).context(type),
            0,
            DropPoint("world", x, 64.0, z),
            1,
            "test",
            DropState(id, phase, 0, 0, null),
        ).also { drops += it }
    }

    private fun compasses(
        onEnd: String = "next",
        radius: Int = 0,
    ) = Compasses(host, onEnd, radius, TestPlayerDispatch(server))

    private fun tracker(index: Int = 0) =
        alex.inventory.contents
            .filterNotNull()[index]
            .persistentDataContainer
            .get(Compasses.TRACKER, PersistentDataType.STRING)

    private val bars = ArrayDeque<net.kyori.adventure.text.Component>()

    private fun bar() = bars.removeFirstOrNull()

    @Test
    @Tag("R-NTF-05")
    fun `a compass points at its drop, and the nearest one when it has none`() {
        val far = drop("far", 200.0, 0.0)
        val near = drop("near", 0.0, 30.0)
        val compasses = compasses()

        compasses.give(alex, far)
        alex.compassTarget.x shouldBe 200.0
        compasses.give(alex, null)
        tracker(0) shouldBe "far"
        tracker(1) shouldBe Compasses.NEAREST
        near.state.phase shouldBe DropPhase.LANDED
    }

    @Test
    @Tag("R-NTF-05")
    fun `when its drop ended a compass follows the next drop`() {
        val first = drop("first", 200.0, 0.0)
        drop("second", 0.0, 40.0)
        val compasses = compasses("next")
        compasses.give(alex, first)

        drops.remove(first)
        compasses.tick(40)

        alex.compassTarget.z shouldBe 40.0
        alex.inventory.contents
            .filterNotNull()
            .size shouldBe 1
    }

    @Test
    @Tag("R-NTF-05")
    fun `when its drop ended a compass can be removed, and one without drops stays`() {
        val first = drop("first", 200.0, 0.0)
        val compasses = compasses("remove")
        compasses.give(alex, first)

        first.state = first.state.copy(phase = DropPhase.ENDED)
        compasses.tick(40)

        alex.inventory.contents
            .filterNotNull()
            .size shouldBe 0

        val keep = compasses("next")
        keep.give(alex, null)
        keep.tick(40)
        alex.inventory.contents
            .filterNotNull()
            .size shouldBe 1
    }

    @Test
    @Tag("R-NTF-06")
    fun `a holder sees the arrow and the distance, and a player in the radius sees them too`() {
        drop("near", 0.0, 30.0)
        val compasses = compasses(radius = 50)
        compasses.tick(10)
        PlainTextComponentSerializer.plainText().serialize(bar()!!) shouldBe "↑ 30 m"

        // The player faces east: a drop to the south is on the right.
        alex.teleport(Location(world, 0.0, 64.0, 0.0, -90f, 0f))
        compasses.tick(10)
        PlainTextComponentSerializer.plainText().serialize(bar()!!) shouldBe "→ 30 m"

        alex.teleport(Location(world, 0.0, 64.0, 100.0, 0f, 0f))
        compasses.tick(10)
        bar().shouldBeNull()

        val held = compasses(radius = 0)
        held.give(alex, null)
        alex.inventory.setItemInMainHand(
            alex.inventory.contents
                .filterNotNull()
                .first(),
        )
        held.tick(10)
        PlainTextComponentSerializer.plainText().serialize(bar()!!) shouldBe "↓ 70 m"
        alex.inventory.setItemInMainHand(org.bukkit.inventory.ItemStack(Material.STICK))
        compasses(radius = 0).tick(10)
        bar().shouldBeNull()
    }
}
