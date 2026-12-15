// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.squaremap

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.MannaService
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.maps.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.bukkit.Location
import org.bukkit.NamespacedKey
import org.bukkit.World
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import xyz.jpenilla.squaremap.api.Key
import xyz.jpenilla.squaremap.api.LayerProvider
import xyz.jpenilla.squaremap.api.MapWorld
import xyz.jpenilla.squaremap.api.Registry
import xyz.jpenilla.squaremap.api.SimpleLayerProvider
import xyz.jpenilla.squaremap.api.Squaremap
import java.util.Optional

@Tag("R-BRG-06")
class SquaremapBridgeTest {
    private val layers = HashMap<Key, LayerProvider>()
    private val registry =
        mockk<Registry<LayerProvider>> {
            every { hasEntry(any()) } answers { firstArg<Key>() in layers }
            every { register(any(), any()) } answers { layers[firstArg()] = secondArg() }
            every { this@mockk.get(any()) } answers { layers.getValue(firstArg()) }
        }
    private val mapWorld = mockk<MapWorld> { every { layerRegistry() } returns registry }
    private val world =
        mockk<World> {
            every { key() } returns NamespacedKey.minecraft("overworld")
            every { key } returns NamespacedKey.minecraft("overworld")
        }
    private val api =
        mockk<Squaremap> {
            every { getWorldIfEnabled(any()) } returns Optional.of(mapWorld)
            every { mapWorlds() } returns listOf(mapWorld)
        }
    private val markers = SquaremapMarkers { api }
    private val at = Location(world, 10.0, 64.0, 20.0)
    private val id = DropId("d")

    private fun layer() = layers.values.single() as SimpleLayerProvider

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
        every { api.getWorldIfEnabled(any()) } returns Optional.empty()

        markers.add(id, at, "", "Crate", 0) shouldBe false
    }

    @Test
    @Tag("R-BRG-01")
    fun `enable registers the map`() {
        val service = mockk<MannaService>(relaxed = true)

        SquaremapBridge(service).enable()

        verify { service.registerMapMarkerProvider(any<SquaremapMarkers>()) }
    }
}
