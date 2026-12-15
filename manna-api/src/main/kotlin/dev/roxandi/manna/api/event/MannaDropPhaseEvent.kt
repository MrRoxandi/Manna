// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.event

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.Phase
import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/**
 * Fired when a drop enters [phase] (R-DROP-01).
 *
 * Not cancellable: only the phase machine moves a drop, and a disabled phase is skipped without
 * firing its events.
 */
public class MannaDropPhaseEvent(
    public val dropId: DropId,
    public val phase: Phase,
) : Event() {
    override fun getHandlers(): HandlerList = HANDLERS

    /** Bukkit plumbing: the shared handler list of this event. */
    public companion object {
        private val HANDLERS = HandlerList()

        /** Required by Bukkit to register listeners for this event. */
        @JvmStatic
        public fun getHandlerList(): HandlerList = HANDLERS
    }
}
