// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.container

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.provider.ContainerProvider
import dev.roxandi.manna.api.provider.ItemProvider
import dev.roxandi.manna.api.registry.ItemProviders
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.SnapshotCatalog
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.domain.ContainerKind
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock

@Tag("R-BRG-01")
class FurnitureCratesTest {
    private lateinit var server: ServerMock
    private val calls = mutableListOf<String>()
    private val warnings = mutableListOf<String>()
    private var placed = true
    private val bridge =
        object : ContainerProvider {
            override fun place(
                location: Location,
                rows: Int,
                title: String,
            ) = false

            override fun place(
                location: Location,
                furniture: String,
                rows: Int,
                title: String,
            ): Boolean {
                calls += "place $furniture at ${location.blockX}"
                return placed
            }

            override fun remove(location: Location): Boolean {
                calls += "remove"
                return true
            }
        }

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        server.addSimpleWorld("world")
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun drop(
        phase: DropPhase,
        furniture: String? = "craftengine:ns:crate",
        kind: ContainerKind = ContainerKind.FURNITURE,
    ): ActiveDrop {
        val base = EXAMPLES_COMPILED.snapshot!!.drops.getValue("common")
        val type: DropType = base.copy(container = base.container.copy(type = kind, furniture = furniture))
        return ActiveDrop(
            DropId("d"),
            type,
            SnapshotCatalog(EXAMPLES_COMPILED.snapshot!!, emptyMap()).context(type),
            0,
            DropPoint("world", 7.0, 64.0, 0.0),
            1,
            "test",
            DropState("d", phase, 0, 0, null),
        )
    }

    @Test
    @Tag("R-CAR-04")
    fun `the furniture stands from the landing to the end of the drop`() {
        val crates = FurnitureCrates(server, { bridge }, warnings::add)

        crates.apply(drop(DropPhase.FALLING), emptyList())
        crates.apply(drop(DropPhase.LANDED), emptyList())
        crates.apply(drop(DropPhase.OPEN), emptyList())
        crates.apply(drop(DropPhase.ENDED), emptyList())

        calls shouldBe listOf("remove", "place craftengine:ns:crate at 7", "remove")
    }

    @Test
    fun `a virtual container, a missing bridge and a missing id place nothing and warn once`() {
        FurnitureCrates(server, { bridge }, warnings::add)
            .apply(drop(DropPhase.LANDED, kind = ContainerKind.VIRTUAL), emptyList())
        calls shouldBe emptyList()

        val none = FurnitureCrates(server, { null }, warnings::add)
        none.apply(drop(DropPhase.LANDED), emptyList())
        none.apply(drop(DropPhase.ENDED), emptyList())
        FurnitureCrates(server, { bridge }, warnings::add).apply(drop(DropPhase.LANDED, furniture = null), emptyList())
        warnings shouldHaveSize 2

        placed = false
        FurnitureCrates(server, { bridge }, warnings::add).apply(drop(DropPhase.LANDED), emptyList())
        warnings shouldHaveSize 3
    }

    @Test
    @Tag("MN-LOOT-003")
    fun `an item id resolves through its provider or the materials, and an unknown one warns once`() {
        val providers = ItemProviders()
        providers.register(
            "craftengine",
            object : ItemProvider {
                override fun create(
                    item: String,
                    amount: Int,
                ) = if (item == "craftengine:ns:ruby") ItemStack(Material.EMERALD, amount) else null

                override fun identify(stack: ItemStack) = null
            },
        )
        val items = ItemResolver(providers, warnings::add)

        items.create("craftengine:ns:ruby", 2)?.type shouldBe Material.EMERALD
        items.create("minecraft:bread")?.type shouldBe Material.BREAD
        items.create("minecraft:water").shouldBeNull()
        items.create("craftengine:ns:none").shouldBeNull()
        items.create("craftengine:ns:none").shouldBeNull()
        items.maxStack("minecraft:bread") shouldBe 64
        items.maxStack("nope") shouldBe 1
        warnings shouldHaveSize 3
    }
}
