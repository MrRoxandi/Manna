// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.dynmap

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.MapMarkerProvider
import org.bukkit.Bukkit
import org.bukkit.Location
import org.dynmap.DynmapCommonAPI
import org.dynmap.markers.MarkerAPI
import org.dynmap.markers.MarkerSet

/** The bridge to Dynmap: `map_marker` shows the drop on its map (R-BRG-06). */
public class DynmapBridge(
    private val service: MannaService,
) {
    /** Registers the map. */
    public fun enable() {
        service.registerMapMarkerProvider(DynmapMarkers())
    }
}

/** A marker with the icon of the mechanic at the point, or a circle for a zone. The markers are not saved. */
internal class DynmapMarkers(
    private val api: () -> MarkerAPI? = {
        (Bukkit.getPluginManager().getPlugin("dynmap") as DynmapCommonAPI?)?.markerAPI
    },
) : MapMarkerProvider {
    override fun add(
        dropId: DropId,
        location: Location,
        icon: String,
        label: String,
        radius: Int,
    ): Boolean {
        remove(dropId)
        val markers = api()
        val set = markers?.let(::set) ?: return false
        val id = dropId.value
        val world = location.world.name
        return if (radius > 0) {
            val r = radius.toDouble()
            set.createCircleMarker(id, label, false, world, location.x, location.y, location.z, r, r, false) != null
        } else {
            val image = markers.getMarkerIcon(icon) ?: markers.getMarkerIcon("default")
            set.createMarker(id, label, world, location.x, location.y, location.z, image, false) != null
        }
    }

    override fun remove(dropId: DropId) {
        val set = api()?.getMarkerSet(SET) ?: return
        set.findMarker(dropId.value)?.deleteMarker()
        set.findCircleMarker(dropId.value)?.deleteMarker()
    }

    private fun set(markers: MarkerAPI): MarkerSet? =
        markers.getMarkerSet(SET) ?: markers.createMarkerSet(SET, "Manna", null, false)

    private companion object {
        const val SET = "manna"
    }
}
