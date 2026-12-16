// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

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
 * Cancelling ends the drop with [dev.roxandi.manna.api.EndReason.CANCELLED]. No carrier is spawned; normal
 * terminal cleanup still runs. This event does not refund a flare paid when the drop was created.
 * [location] is a snapshot: changing it does not move the carrier.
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

    /** Drop identity as a plain string for Java listeners. */
    public val dropKey: String get() = dropId.value

    /** Drop type identity as a plain string for Java listeners. */
    public val typeKey: String get() = typeId.value

    override fun getHandlers(): HandlerList = HANDLERS

    /** Bukkit plumbing: the shared handler list of this event. */
    public companion object {
        private val HANDLERS = HandlerList()

        /** Required by Bukkit to register listeners for this event. */
        @JvmStatic
        public fun getHandlerList(): HandlerList = HANDLERS
    }
}
