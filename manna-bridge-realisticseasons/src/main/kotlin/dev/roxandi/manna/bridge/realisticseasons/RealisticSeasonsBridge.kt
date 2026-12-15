// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.realisticseasons

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.SeasonProvider
import org.bukkit.Location
import org.bukkit.World

/** The bridge to RealisticSeasons: `season()` and `temperature()` in conditions come from that plugin. */
public class RealisticSeasonsBridge(
    private val service: MannaService,
) {
    /** Registers the season provider; fails when the plugin has no such API. */
    public fun enable() {
        service.registerSeasonProvider(RealisticSeasons(Class.forName(API)))
    }

    private companion object {
        const val API = "me.casperge.realisticseasons.api.SeasonsAPI"
    }
}

/** `SeasonsAPI` as its wiki describes it: `getInstance()`, `getSeason(World)` and `getAirTemperature(Location)`. */
internal class RealisticSeasons(
    type: Class<*>,
) : SeasonProvider {
    private val api = type.getMethod("getInstance").invoke(null)
    private val seasonOf = type.getMethod("getSeason", World::class.java)
    private val airOf = type.getMethod("getAirTemperature", Location::class.java)

    /** The season in lower case, such as `winter`; empty for a world without seasons. */
    override fun season(location: Location): String =
        (seasonOf.invoke(api, location.world) as Enum<*>?)?.name?.lowercase().orEmpty()

    override fun temperature(location: Location): Double = (airOf.invoke(api, location) as Number).toDouble()
}
