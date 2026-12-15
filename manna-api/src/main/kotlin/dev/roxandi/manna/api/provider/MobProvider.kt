// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import org.bukkit.Location
import org.bukkit.entity.Entity

/**
 * Spawns the guards of a drop from a mob plugin, for `spawn_mob{mythic}` (R-BRG-05).
 *
 * The core tags every guard with the drop id and counts it, so `guards_alive()` and `landed.lock_until_guards_dead`
 * work the same for any provider.
 */
public fun interface MobProvider {
    /** Spawns one mob [mobId] at [location]; null when there is no such mob. */
    public fun spawn(
        mobId: String,
        location: Location,
    ): Entity?
}
