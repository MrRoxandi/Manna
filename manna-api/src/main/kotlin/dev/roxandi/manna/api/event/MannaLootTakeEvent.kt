// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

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
 * Cancelling denies the take before reservation and keeps the entry available (R-PROT-06).
 * Listeners run synchronously on the Manna coordinator. On Folia, schedule entity/inventory access on
 * [player]'s scheduler; do not block waiting for it.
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
