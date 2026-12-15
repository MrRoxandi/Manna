// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.schedule

/**
 * The stored state of one schedule (ARCHITECTURE section 5, R-SCH-08, R-SCH-09). It is a value: the engine returns a
 * new one and the runtime persists it, so a pause and the counters survive a restart.
 */
public data class ScheduleState(
    /** The next moment of firing; a moment in the past after a start means the catch-up rule applies. */
    public val nextAt: Long? = null,
    /** The moment of the last firing, or null when the schedule never fired. */
    public val lastAt: Long? = null,
    public val paused: Boolean = false,
    /** The retries already used for [lastAt]; see [OnFail.Retry]. */
    public val retries: Int = 0,
    /** The type chosen at the last firing, a hint until the next pick (R-SCH-08 `next`). */
    public val lastPicked: String? = null,
    /** `skip` was asked while the schedule waits for an opener. */
    public val skipNext: Boolean = false,
    /** A deferred firing waits for its deadline (R-SCH-07 `wait_until_true`); [cause] names the failure. */
    public val pending: Pending? = null,
    /** `pause` was asked during [lastAt], so firing it for the first time does not interrupt it. */
    public val pausedWhenDue: Boolean = false,
) {
    /** A firing that failed and waits for another chance, or for the next moment when [retries] is spent. */
    public data class Pending(
        public val deadline: Long,
        public val cause: String,
    )

    public val isPaused: Boolean get() = paused || pausedWhenDue

    public fun pause(): ScheduleState = if (isPaused) this else copy(paused = true)

    public fun resume(): ScheduleState = if (!isPaused) this else copy(paused = false, pausedWhenDue = false)

    /** Skips the next moment: one waiting for its deadline now, or the next one of the schedule (R-SCH-08). */
    public fun skip(): ScheduleState =
        if (pending != null) {
            copy(pending = null, retries = 0, skipNext = false)
        } else {
            copy(skipNext = true)
        }
}
