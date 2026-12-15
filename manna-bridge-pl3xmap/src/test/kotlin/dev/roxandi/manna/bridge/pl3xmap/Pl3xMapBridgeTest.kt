// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.pl3xmap

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.MannaService
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.maps.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.pl3x.map.core.Pl3xMap
import net.pl3x.map.core.markers.layer.Layer
import net.pl3x.map.core.markers.layer.SimpleLayer
import net.pl3x.map.core.registry.Registry
import net.pl3x.map.core.registry.WorldRegistry
import org.bukkit.Location
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import net.pl3x.map.core.world.World as MapWorld
import org.bukkit.World as BukkitWorld

@Tag("R-BRG-06")
class Pl3xMapBridgeTest {
    private val layers = HashMap<String, Layer>()
    private val registry =
        mockk<Registry<Layer>> {
            every { has(any()) } answers { firstArg<String>() in layers }
            every { register(any<String>(), any()) } answers {
                layers[firstArg()] = secondArg()
                secondArg()
            }
            every { this@mockk.get(any()) } answers { layers[firstArg()] }
        }
    private val mapWorld = mockk<MapWorld> { every { layerRegistry } returns registry }
    private val worlds =
        mockk<WorldRegistry> {
            every { this@mockk.get("world") } returns mapWorld
            every { values() } returns mutableListOf(mapWorld)
        }
    private val api = mockk<Pl3xMap> { every { worldRegistry } returns worlds }
    private val markers = Pl3xMapMarkers { api }
    private val world = mockk<BukkitWorld> { every { name } returns "world" }
    private val at = Location(world, 10.0, 64.0, 20.0)
    private val id = DropId("d")

    private fun layer() = layers.values.single() as SimpleLayer

    @Test
    fun `a drop is one marker of the layer and removing twice is fine`() {
        markers.add(id, at, "", "Crate", 0) shouldBe true
        markers.add(id, at, "", "Crate", 100)
        layer().registeredMarkers() shouldHaveSize 1

        markers.remove(id)
        markers.remove(id)
        layer().registeredMarkers().shouldBeEmpty()
    }

    @Test
    fun `a world without a map shows nothing`() {
        every { worlds.get("world") } returns null

        markers.add(id, at, "", "Crate", 0) shouldBe false
    }

    @Test
    @Tag("R-BRG-01")
    fun `enable registers the map`() {
        val service = mockk<MannaService>(relaxed = true)

        Pl3xMapBridge(service).enable()

        verify { service.registerMapMarkerProvider(any<Pl3xMapMarkers>()) }
    }
}
