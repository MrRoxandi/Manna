// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import org.bukkit.Location
import org.bukkit.entity.Player

/**
 * Renders a drop container as furniture of another plugin, for `container.type: furniture`
 * (DSL section 3.2).
 *
 * The loot itself stays in Manna's virtual container; the bridge only shows the furniture and
 * forwards its clicks.
 */
public interface ContainerProvider {
    /**
     * Places the furniture at [location].
     *
     * @param rows the container height in rows, 1 to 6.
     * @param title the container title as a MiniMessage string.
     * @return true when the furniture was placed.
     */
    public fun place(
        location: Location,
        rows: Int,
        title: String,
    ): Boolean

    /**
     * Removes the furniture placed at [location].
     *
     * @return true when something was removed; removing twice is not an error.
     */
    public fun remove(location: Location): Boolean

    /**
     * Places [furniture] at [location]; a provider with one furniture only may ignore the id.
     *
     * @param furniture the id of `container.furniture`, such as `craftengine:ns:crate`.
     * @return true when the furniture was placed.
     */
    public fun place(
        location: Location,
        furniture: String,
        rows: Int,
        title: String,
    ): Boolean = place(location, rows, title)

    /** Tells the core who clicked the furniture at a location; a later listener replaces the former. */
    public fun onClick(listener: (Location, Player) -> Unit) {
    }
}
