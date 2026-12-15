// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import dev.roxandi.manna.api.DropId
import org.bukkit.Location

/**
 * Keeps a temporary region around a drop, created by the `wg_region` action and removed on cleanup
 * (R-BRG-02, R-DESP-05).
 */
public interface RegionService {
    /**
     * Creates the region of [dropId] around [location].
     *
     * @param radius the region radius in blocks.
     * @return true when the region exists; false keeps the drop running without protection.
     */
    public fun create(
        dropId: DropId,
        location: Location,
        radius: Int,
    ): Boolean

    /**
     * Creates the region of [dropId] around [location], [height] blocks high, with [flags] by name (`wg_region`).
     * A service that has no use for the extra arguments keeps this default.
     */
    public fun create(
        dropId: DropId,
        location: Location,
        radius: Int,
        height: Int,
        flags: Map<String, String>,
    ): Boolean = create(dropId, location, radius)

    /**
     * Removes the regions of drops that are not in [active], left by a stop or a crash before the cleanup (R-DESP-05).
     */
    public fun retain(active: Set<DropId>) {}

    /** Removes the region of [dropId]; removing twice is not an error. */
    public fun remove(dropId: DropId)
}
