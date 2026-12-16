// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

import org.bukkit.event.HandlerList

/**
 * A logical opening milestone. [percent] is present for [Phase.PROGRESS];
 * [reason] is present for [Phase.INTERRUPTED].
 */
public class MannaDropOpeningEvent(
    drop: DropEventSnapshot,
    public val phase: Phase,
    public val playerName: String,
    public val percent: Int?,
    public val reason: String?,
) : MannaDropEvent(drop) {
    /** The milestones emitted by the opening flow. Progress uses configured percentage marks. */
    public enum class Phase {
        STARTED,
        PROGRESS,
        INTERRUPTED,
        OPENED,
    }

    override fun getHandlers(): HandlerList = HANDLERS

    /** Bukkit's shared listener list for this event. */
    public companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        public fun getHandlerList(): HandlerList = HANDLERS
    }
}
