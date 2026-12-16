// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

import org.bukkit.event.HandlerList

/** Manna refused a loot attempt for the given [reason]. */
public class MannaLootDeniedEvent(
    drop: DropEventSnapshot,
    public val playerName: String,
    public val reason: String,
) : MannaDropEvent(drop) {
    override fun getHandlers(): HandlerList = HANDLERS

    /** Bukkit's shared listener list for this event. */
    public companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        public fun getHandlerList(): HandlerList = HANDLERS
    }
}
