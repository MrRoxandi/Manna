// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.DropTypeId
import dev.roxandi.manna.api.EndReason
import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/**
 * Fired when a drop ends, for every reason of R-DROP-10.
 *
 * Not cancellable: the cleanup of R-DESP-05 always runs. The event only reports [reason].
 */
public class MannaDropEndEvent(
    public val dropId: DropId,
    public val typeId: DropTypeId,
    public val reason: EndReason,
) : Event() {
    /** Drop identity as a plain string for Java listeners. */
    public val dropKey: String get() = dropId.value

    /** Drop type identity as a plain string for Java listeners. */
    public val typeKey: String get() = typeId.value

    /** End reason as a plain string for Java listeners. */
    public val reasonKey: String get() = reason.key

    override fun getHandlers(): HandlerList = HANDLERS

    /** Bukkit plumbing: the shared handler list of this event. */
    public companion object {
        private val HANDLERS = HandlerList()

        /** Required by Bukkit to register listeners for this event. */
        @JvmStatic
        public fun getHandlerList(): HandlerList = HANDLERS
    }
}
