// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.event

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.Rarity
import org.bukkit.entity.Player
import org.bukkit.event.Cancellable
import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/**
 * Fired when [player] takes a loot entry from [slot] (R-PROT-02).
 *
 * Cancelling denies the take and keeps the stack in its slot; the take itself is atomic and never
 * waits for a listener (R-PROT-06).
 */
public class MannaLootTakeEvent(
    public val dropId: DropId,
    public val player: Player,
    public val slot: Int,
    public val itemName: String,
    public val amount: Int,
    public val rarity: Rarity,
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
