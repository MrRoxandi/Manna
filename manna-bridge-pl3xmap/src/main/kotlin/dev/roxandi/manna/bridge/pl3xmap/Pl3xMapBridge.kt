// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.pl3xmap

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.MapMarkerProvider
import net.pl3x.map.core.Pl3xMap
import net.pl3x.map.core.markers.layer.SimpleLayer
import net.pl3x.map.core.markers.marker.Marker
import net.pl3x.map.core.markers.option.Options
import org.bukkit.Location

/** The bridge to Pl3xMap: `map_marker` shows the drop on its map (R-BRG-06). */
public class Pl3xMapBridge(
    private val service: MannaService,
) {
    /** Registers the map. */
    public fun enable() {
        service.registerMapMarkerProvider(Pl3xMapMarkers())
    }
}

/**
 * A circle at the point, small for an exact marker. The icon of the mechanic is not used: Pl3xMap draws only icons
 * registered with it as images.
 */
internal class Pl3xMapMarkers(
    private val api: () -> Pl3xMap = Pl3xMap::api,
) : MapMarkerProvider {
    override fun add(
        dropId: DropId,
        location: Location,
        icon: String,
        label: String,
        radius: Int,
    ): Boolean {
        remove(dropId)
        val world = api().worldRegistry.get(location.world.name) ?: return false
        if (!world.layerRegistry.has(LAYER)) {
            world.layerRegistry.register(LAYER, SimpleLayer(LAYER) { "Manna" })
        }
        val size = if (radius > 0) radius.toDouble() else EXACT
        val circle = Marker.circle("manna_${dropId.value}", location.x, location.z, size)
        circle.options = Options.builder().tooltipContent(label).build()
        (world.layerRegistry.get(LAYER) as SimpleLayer).addMarker(circle)
        return true
    }

    override fun remove(dropId: DropId) {
        api()
            .worldRegistry
            .values()
            .mapNotNull { it.layerRegistry.get(LAYER) as SimpleLayer? }
            .forEach { it.removeMarker("manna_${dropId.value}") }
    }

    private companion object {
        const val LAYER = "manna"
        const val EXACT = 4.0
    }
}
