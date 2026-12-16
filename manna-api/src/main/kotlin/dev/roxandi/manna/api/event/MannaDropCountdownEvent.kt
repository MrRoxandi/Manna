// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

import org.bukkit.event.HandlerList

/** An announcement crossed a countdown threshold. [remainingMillis] is measured when it was processed. */
public class MannaDropCountdownEvent(
    drop: DropEventSnapshot,
    public val thresholdMillis: Long,
    public val remainingMillis: Long,
) : MannaDropEvent(drop) {
    override fun getHandlers(): HandlerList = HANDLERS

    /** Bukkit's shared listener list for this event. */
    public companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        public fun getHandlerList(): HandlerList = HANDLERS
    }
}
