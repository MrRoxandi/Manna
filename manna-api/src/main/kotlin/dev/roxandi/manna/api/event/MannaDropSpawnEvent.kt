// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.event

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.DropTypeId
import org.bukkit.Location
import org.bukkit.event.Cancellable
import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/**
 * Fired when the carrier of a drop is put into the world at [location], before anything is shown
 * (R-CAR-02, R-CAR-03).
 *
 * Cancelling ends the drop with [dev.roxandi.manna.api.EndReason.CANCELLED]; no carrier exists yet, so
 * there is nothing to clean up.
 */
public class MannaDropSpawnEvent(
    public val dropId: DropId,
    public val typeId: DropTypeId,
    public val location: Location,
) : Event(),
    Cancellable {
    private var cancelled = false

    override fun isCancelled(): Boolean = cancelled

    override fun setCancelled(cancel: Boolean) {
        cancelled = cancel
    }

    override fun getHandlers(): HandlerList = HANDLERS

    /** Bukkit plumbing: the shared handler list of this event. */
    public companion object {
        private val HANDLERS = HandlerList()

        /** Required by Bukkit to register listeners for this event. */
        @JvmStatic
        public fun getHandlerList(): HandlerList = HANDLERS
    }
}
