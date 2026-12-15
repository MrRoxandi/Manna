// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.map

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.provider.MapMarkerProvider
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.IntentApplier
import dev.roxandi.manna.engine.machine.Intent
import org.bukkit.Location

/** The markers of the drops on the web maps of the server (R-BRG-06); every map that registered gets each of them. */
internal class MapMarkers(
    private val maps: List<MapMarkerProvider>,
    private val warn: (String) -> Unit,
) : IntentApplier {
    private var warned = false

    fun add(
        id: DropId,
        location: Location,
        icon: String,
        label: String,
        radius: Int,
    ) {
        if (maps.isEmpty() && !warned) {
            warned = true
            warn("MN-BRG-001: map_marker needs a web map bridge; no marker was made")
        }
        maps.forEach { it.add(id, location, icon, label, radius) }
    }

    fun remove(id: DropId) {
        maps.forEach { it.remove(id) }
    }

    // R-DESP-05: the marker leaves with its drop.
    override fun apply(
        drop: ActiveDrop,
        intents: List<Intent>,
    ) {
        if (Intent.Cleanup in intents) remove(drop.id)
    }
}
