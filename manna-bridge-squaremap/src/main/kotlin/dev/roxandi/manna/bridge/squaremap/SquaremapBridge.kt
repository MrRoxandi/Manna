// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.squaremap

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.MapMarkerProvider
import org.bukkit.Location
import xyz.jpenilla.squaremap.api.BukkitAdapter
import xyz.jpenilla.squaremap.api.Key
import xyz.jpenilla.squaremap.api.Point
import xyz.jpenilla.squaremap.api.SimpleLayerProvider
import xyz.jpenilla.squaremap.api.Squaremap
import xyz.jpenilla.squaremap.api.SquaremapProvider
import xyz.jpenilla.squaremap.api.marker.Marker
import xyz.jpenilla.squaremap.api.marker.MarkerOptions

/** The bridge to squaremap: `map_marker` shows the drop on its map (R-BRG-06). */
public class SquaremapBridge(
    private val service: MannaService,
) {
    /** Registers the map. */
    public fun enable() {
        service.registerMapMarkerProvider(SquaremapMarkers())
    }
}

/**
 * A circle at the point, small for an exact marker. The icon of the mechanic is not used: squaremap draws only icons
 * registered with it as images.
 */
internal class SquaremapMarkers(
    private val api: () -> Squaremap = SquaremapProvider::get,
) : MapMarkerProvider {
    override fun add(
        dropId: DropId,
        location: Location,
        icon: String,
        label: String,
        radius: Int,
    ): Boolean {
        remove(dropId)
        val world = api().getWorldIfEnabled(BukkitAdapter.worldIdentifier(location.world)).orElse(null) ?: return false
        if (!world.layerRegistry().hasEntry(LAYER)) {
            world.layerRegistry().register(LAYER, SimpleLayerProvider.builder("Manna").build())
        }
        val size = if (radius > 0) radius.toDouble() else EXACT
        val circle = Marker.circle(Point.of(location.x, location.z), size)
        circle.markerOptions(MarkerOptions.builder().hoverTooltip(label))
        (world.layerRegistry().get(LAYER) as SimpleLayerProvider).addMarker(Key.of("manna_${dropId.value}"), circle)
        return true
    }

    override fun remove(dropId: DropId) {
        api()
            .mapWorlds()
            .filter { it.layerRegistry().hasEntry(LAYER) }
            .forEach {
                (
                    it.layerRegistry().get(
                        LAYER,
                    ) as SimpleLayerProvider
                ).removeMarker(Key.of("manna_${dropId.value}"))
            }
    }

    private companion object {
        val LAYER: Key = Key.of("manna")
        const val EXACT = 4.0
    }
}
