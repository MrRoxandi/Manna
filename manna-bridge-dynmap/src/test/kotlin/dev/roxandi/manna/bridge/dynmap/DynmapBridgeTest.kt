// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.dynmap

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.MannaService
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.bukkit.Location
import org.bukkit.World
import org.dynmap.markers.CircleMarker
import org.dynmap.markers.Marker
import org.dynmap.markers.MarkerAPI
import org.dynmap.markers.MarkerIcon
import org.dynmap.markers.MarkerSet
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-BRG-06")
class DynmapBridgeTest {
    private val marker = mockk<Marker>(relaxed = true)
    private val circle = mockk<CircleMarker>(relaxed = true)
    private val set = mockk<MarkerSet>(relaxed = true)
    private val icon = mockk<MarkerIcon>()
    private val api =
        mockk<MarkerAPI> {
            every { getMarkerSet("manna") } returns null andThen set
            every { createMarkerSet("manna", "Manna", null, false) } returns set
            every { getMarkerIcon("chest") } returns null
            every { getMarkerIcon("default") } returns icon
        }
    private val markers = DynmapMarkers { api }
    private val world = mockk<World> { every { name } returns "world" }
    private val at = Location(world, 10.0, 64.0, 20.0)
    private val id = DropId("d")

    @Test
    fun `a point is a marker with a known icon, a zone a circle`() {
        every { set.createMarker("d", "Crate", "world", 10.0, 64.0, 20.0, icon, false) } returns marker
        every {
            set.createCircleMarker("d", "Crate", false, "world", 10.0, 64.0, 20.0, 100.0, 100.0, false)
        } returns circle

        markers.add(id, at, "chest", "Crate", 0) shouldBe true
        markers.add(id, at, "chest", "Crate", 100) shouldBe true
    }

    @Test
    fun `removing deletes what is there`() {
        every { api.getMarkerSet("manna") } returns set
        every { set.findMarker("d") } returns marker andThen null
        every { set.findCircleMarker("d") } returns circle andThen null

        markers.remove(id)
        markers.remove(id)

        verify(exactly = 1) { marker.deleteMarker() }
        verify(exactly = 1) { circle.deleteMarker() }
    }

    @Test
    fun `without the marker API nothing is shown`() {
        DynmapMarkers { null }.add(id, at, "", "Crate", 0) shouldBe false
        DynmapMarkers { null }.remove(id)
    }

    @Test
    @Tag("R-BRG-01")
    fun `enable registers the map`() {
        val service = mockk<MannaService>(relaxed = true)

        DynmapBridge(service).enable()

        verify { service.registerMapMarkerProvider(any<DynmapMarkers>()) }
    }
}
