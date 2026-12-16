// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

import org.bukkit.event.HandlerList

/** A player crossed a tracked [radius] around the drop; [entering] distinguishes entry from exit. */
public class MannaDropProximityEvent(
    drop: DropEventSnapshot,
    public val playerName: String,
    public val radius: Int,
    public val entering: Boolean,
) : MannaDropEvent(drop) {
    override fun getHandlers(): HandlerList = HANDLERS

    /** Bukkit's shared listener list for this event. */
    public companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        public fun getHandlerList(): HandlerList = HANDLERS
    }
}
