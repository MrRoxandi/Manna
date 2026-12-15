// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.machine

/**
 * Brings a stored drop back after a restart (R-PERS-02, R-PERS-03). The time the server was off does not count: every
 * timer of the drop moves forward by it, except [DropState.createdAt], which `max_age` reads by the wall clock.
 * Everything a player was doing (holds, clicks, viewers, players near) is gone with the players.
 */
public object DropRestore {
    /** The state saved at [savedAt], resumed at [now]. */
    public fun restore(
        state: DropState,
        savedAt: Long,
        now: Long,
        rules: MachineRules,
    ): DropState {
        if (state.isEnded) return state
        val offline = (now - savedAt).coerceAtLeast(0)
        val shifted =
            state.copy(
                since = state.since + offline,
                deadline = state.deadline?.let { it + offline },
                revealDue = state.revealDue.map { it + offline },
                nearby = emptyMap(),
                playersInRadii = emptyMap(),
                holds = emptyMap(),
                progressMarks = emptyMap(),
                clicks = emptyMap(),
                viewers = emptySet(),
            )
        return when (shifted.phase) {
            // The carrier lands at its point at once, with no animation: the next wake enters `landed`.
            DropPhase.FALLING -> {
                shifted.copy(deadline = now)
            }

            // The lock is over in `opening`; the drop waits for an opener again, the hold progress starts from zero.
            DropPhase.OPENING -> {
                shifted.copy(
                    phase = DropPhase.LANDED,
                    unlocked = true,
                    deadline = shifted.since + rules.maxWait,
                    opener = null,
                )
            }

            else -> {
                shifted
            }
        }
    }
}
