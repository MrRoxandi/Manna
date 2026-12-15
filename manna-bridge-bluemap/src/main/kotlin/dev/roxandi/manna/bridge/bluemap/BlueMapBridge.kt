// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.bluemap

import com.flowpowered.math.vector.Vector2i
import com.flowpowered.math.vector.Vector3d
import de.bluecolored.bluemap.api.BlueMapAPI
import de.bluecolored.bluemap.api.markers.Marker
import de.bluecolored.bluemap.api.markers.MarkerSet
import de.bluecolored.bluemap.api.markers.POIMarker
import de.bluecolored.bluemap.api.markers.ShapeMarker
import de.bluecolored.bluemap.api.math.Shape
import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.MapMarkerProvider
import org.bukkit.Location

/** The bridge to BlueMap: `map_marker` shows the drop on its maps (R-BRG-06). */
public class BlueMapBridge(
    private val service: MannaService,
) {
    /** Registers the map. */
    public fun enable() {
        service.registerMapMarkerProvider(BlueMapMarkers())
    }
}

/** A point of interest at the point, or a circle for a zone, on every map of the world of the drop. */
internal class BlueMapMarkers(
    private val api: () -> BlueMapAPI? = { BlueMapAPI.getInstance().orElse(null) },
) : MapMarkerProvider {
    override fun add(
        dropId: DropId,
        location: Location,
        icon: String,
        label: String,
        radius: Int,
    ): Boolean {
        remove(dropId)
        val maps =
            api()
                ?.getWorld(location.world)
                ?.orElse(null)
                ?.maps
                .orEmpty()
        maps.forEach { map ->
            val set = map.markerSets.getOrPut(SET) { MarkerSet("Manna") }
            set.markers[dropId.value] = marker(location, icon, label, radius)
        }
        return maps.isNotEmpty()
    }

    override fun remove(dropId: DropId) {
        api()?.maps?.forEach { it.markerSets[SET]?.markers?.remove(dropId.value) }
    }

    private fun marker(
        location: Location,
        icon: String,
        label: String,
        radius: Int,
    ): Marker {
        if (radius > 0) {
            val circle = Shape.createCircle(location.x, location.z, radius.toDouble(), SEGMENTS)
            return ShapeMarker(label, circle, location.y.toFloat())
        }
        val point = POIMarker(label, Vector3d(location.x, location.y, location.z))
        if (icon.isNotBlank()) point.setIcon(icon, Vector2i(0, 0))
        return point
    }

    private companion object {
        const val SET = "manna"
        const val SEGMENTS = 32
    }
}
