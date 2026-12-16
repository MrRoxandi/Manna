// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.Rarity
import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/**
 * Fired when one loot entry becomes available in the logical reveal at [slot] (R-REV-10).
 * Delivery of visual changes may still be queued on a Folia region or player scheduler.
 *
 * Not cancellable: the reveal plan is built once and must play out as planned (R-REV-01).
 */
public class MannaLootRevealEvent(
    public val dropId: DropId,
    public val slot: Int,
    public val itemName: String,
    public val amount: Int,
    public val rarity: Rarity,
) : Event() {
    /** Drop identity as a plain string for Java listeners. */
    public val dropKey: String get() = dropId.value

    override fun getHandlers(): HandlerList = HANDLERS

    /** Bukkit plumbing: the shared handler list of this event. */
    public companion object {
        private val HANDLERS = HandlerList()

        /** Required by Bukkit to register listeners for this event. */
        @JvmStatic
        public fun getHandlerList(): HandlerList = HANDLERS
    }
}
