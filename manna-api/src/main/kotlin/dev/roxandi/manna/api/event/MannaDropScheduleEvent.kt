// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.DropTypeId
import org.bukkit.event.Cancellable
import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/**
 * Fired when a schedule is about to create a drop, before the drop exists: phase `scheduled` and the
 * `on: schedule` event (R-DROP-01, DSL section 11).
 *
 * Cancelling skips this firing of the schedule; the schedule keeps its next moment.
 */
public class MannaDropScheduleEvent(
    public val dropId: DropId,
    public val typeId: DropTypeId,
    public val caller: String,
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
