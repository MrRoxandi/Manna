// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import org.bukkit.Location

/**
 * Supplies the season and temperature of a point for `season()` and `temperature()` in conditions
 * (DSL section 10).
 */
public interface SeasonProvider {
    /**
     * The season at [location].
     *
     * @return the season name as written by the providing plugin.
     */
    public fun season(location: Location): String

    /**
     * The temperature at [location].
     *
     * @return the temperature in the scale of the providing plugin.
     */
    public fun temperature(location: Location): Double
}
