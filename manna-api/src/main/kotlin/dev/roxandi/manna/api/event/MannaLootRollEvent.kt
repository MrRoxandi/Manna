// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.event

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.DropTypeId
import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/**
 * Fired once when the loot of a drop is rolled, at the transition to `landed` (R-LOOT-01).
 *
 * [entryCount] is how many entries the roll produced. The rolled items stay in the engine, so a
 * listener observes the roll without being able to rewrite it.
 */
public class MannaLootRollEvent(
    public val dropId: DropId,
    public val typeId: DropTypeId,
    public val entryCount: Int,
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
