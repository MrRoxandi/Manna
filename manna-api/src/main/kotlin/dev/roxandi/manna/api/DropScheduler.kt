package dev.roxandi.manna.api

import org.bukkit.Location

/**
 * Runs work in the region that owns a location: the only way the runtime touches the world
 * (ARCHITECTURE section 6).
 *
 * A Paper implementation follows in v0.1 and a Folia one replaces it without changing callers, so
 * nothing outside the implementation may schedule its own tasks.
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
