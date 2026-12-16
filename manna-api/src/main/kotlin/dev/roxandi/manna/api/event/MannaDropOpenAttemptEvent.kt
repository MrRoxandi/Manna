// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

import org.bukkit.event.HandlerList
import java.util.UUID

/** A player is about to start opening an unlocked drop. Cancelling leaves the drop unopened. */
public class MannaDropOpenAttemptEvent(
    drop: DropEventSnapshot,
    public val playerId: UUID,
    public val playerName: String,
) : MannaCancellableDropEvent(drop) {
    override fun getHandlers(): HandlerList = HANDLERS

    /** Bukkit's shared listener list for this event. */
    public companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        public fun getHandlerList(): HandlerList = HANDLERS
    }
}
