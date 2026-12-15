// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api

import org.bukkit.Location

/**
 * Runs work in the region that owns a location: the only way the runtime touches the world
 * (ARCHITECTURE section 6).
 *
 * One internal adapter implements it with MCCoroutine Folia for both platforms, so nothing outside
 * the adapter may schedule its own tasks.
 */
public interface DropScheduler {
    /** Runs [task] on the region thread that owns [location]. */
    public fun runAt(
        location: Location,
        task: Runnable,
    ): TaskHandle

    /** Runs [task] on the region thread that owns [location] after [delayTicks] ticks. */
    public fun runAtLater(
        location: Location,
        delayTicks: Long,
        task: Runnable,
    ): TaskHandle

    /** Runs [task] on the global (main) thread. */
    public fun runGlobal(task: Runnable): TaskHandle

    /** Runs [task] asynchronously, outside the region and the main thread. */
    public fun runAsync(task: Runnable): TaskHandle

    /** Cancels the task behind [handle]; cancelling a finished task does nothing. */
    public fun cancel(handle: TaskHandle)
}
