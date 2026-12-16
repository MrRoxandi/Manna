// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

import org.bukkit.event.HandlerList
import java.util.UUID

/** Loot delivery was confirmed in the runtime. This does not imply a database commit. */
public class MannaLootTakenEvent(
    drop: DropEventSnapshot,
    public val playerId: UUID,
    public val playerName: String,
    public val loot: DropLootSnapshot,
) : MannaDropEvent(drop) {
    override fun getHandlers(): HandlerList = HANDLERS

    /** Bukkit's shared listener list for this event. */
    public companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        public fun getHandlerList(): HandlerList = HANDLERS
    }
}
