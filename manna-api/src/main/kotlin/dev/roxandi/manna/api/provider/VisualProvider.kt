// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import dev.roxandi.manna.api.DropId
import org.bukkit.Location

/**
 * Draws the carrier of a drop as an animated model through another plugin, for
 * `carrier.visual.type: model` (R-CAR-04).
 *
 * Without a provider the core falls back to `carrier.visual.fallback`, so a missing bridge never
 * hides a drop.
 */
public interface VisualProvider {
    /**
     * Spawns the model that stands for the drop.
     *
     * @param model the model id from `carrier.visual.model`.
     * @return true when the model is visible; false makes the core use its fallback.
     */
    public fun spawn(
        dropId: DropId,
        location: Location,
        model: String,
    ): Boolean

    /**
     * Plays one model animation: `fall`, `land`, `idle`, `open` or `empty` (R-CAR-04).
     *
     * @return true when the animation started.
     */
    public fun animate(
        dropId: DropId,
        animation: String,
    ): Boolean

    /** Moves the model with its falling crate. */
    public fun move(
        dropId: DropId,
        location: Location,
    ) {
    }

    /** Removes the model and its animation state; removing twice is not an error. */
    public fun remove(dropId: DropId)
}
