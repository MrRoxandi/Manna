// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

import org.bukkit.event.HandlerList

/** A player died near the drop. [killerName] is absent when no player killer is known. */
public class MannaDropNearbyDeathEvent(
    drop: DropEventSnapshot,
    public val playerName: String,
    public val killerName: String?,
) : MannaDropEvent(drop) {
    override fun getHandlers(): HandlerList = HANDLERS

    /** Bukkit's shared listener list for this event. */
    public companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        public fun getHandlerList(): HandlerList = HANDLERS
    }
}
