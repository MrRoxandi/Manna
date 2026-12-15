// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.bluemap

import de.bluecolored.bluemap.api.BlueMapAPI
import de.bluecolored.bluemap.api.BlueMapMap
import de.bluecolored.bluemap.api.BlueMapWorld
import de.bluecolored.bluemap.api.markers.MarkerSet
import de.bluecolored.bluemap.api.markers.POIMarker
import de.bluecolored.bluemap.api.markers.ShapeMarker
import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.MannaService
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.bukkit.Location
import org.bukkit.World
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

@Tag("R-BRG-06")
class BlueMapBridgeTest {
    private val sets = ConcurrentHashMap<String, MarkerSet>()
    private val map = mockk<BlueMapMap> { every { markerSets } returns sets }
    private val world = mockk<World>()
    private val api =
        mockk<BlueMapAPI> {
            val mapped = mockk<BlueMapWorld> { every { maps } returns listOf(map) }
            every { getWorld(world) } returns Optional.of(mapped)
            every { maps } returns listOf(map)
        }
    private val markers = BlueMapMarkers { api }
    private val at = Location(world, 10.0, 64.0, 20.0)
    private val id = DropId("d")

    @Test
    fun `a point is a marker, a zone a shape, and removing twice is fine`() {
        markers.add(id, at, "", "Crate", 0) shouldBe true
        sets.getValue("manna").markers["d"].shouldBeInstanceOf<POIMarker>()
        markers.add(id, at, "icon.png", "Crate", 0)
        (sets.getValue("manna").markers["d"] as POIMarker).iconAddress shouldBe "icon.png"
        markers.add(id, at, "", "Crate", 100)
        sets.getValue("manna").markers["d"].shouldBeInstanceOf<ShapeMarker>()

        markers.remove(id)
        markers.remove(id)
        sets.getValue("manna").markers.shouldBeEmpty()
    }

    @Test
    fun `nothing is shown before the map is ready`() {
        BlueMapMarkers { null }.add(id, at, "", "Crate", 0) shouldBe false
        BlueMapMarkers { null }.remove(id)
    }

    @Test
    @Tag("R-BRG-01")
    fun `enable registers the map`() {
        val service = mockk<MannaService>(relaxed = true)

        BlueMapBridge(service).enable()

        verify { service.registerMapMarkerProvider(any<BlueMapMarkers>()) }
    }
}
