package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropScheduler
import dev.roxandi.manna.api.TaskHandle
import org.bukkit.Location
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitTask

/**
 * The [DropScheduler] of Paper: one main thread owns every region, so the location only matters to Folia
 * (ARCHITECTURE section 6). The only class of Manna that touches the Bukkit scheduler.
 */
internal class PaperDropScheduler(
    private val plugin: Plugin,
) : DropScheduler {
    private val scheduler get() = plugin.server.scheduler

    override fun runAt(
        location: Location,
        task: Runnable,
    ): TaskHandle = PaperTask(scheduler.runTask(plugin, task))

    override fun runAtLater(
        location: Location,
        delayTicks: Long,
        task: Runnable,
    ): TaskHandle = PaperTask(scheduler.runTaskLater(plugin, task, delayTicks))

    override fun runGlobal(task: Runnable): TaskHandle = PaperTask(scheduler.runTask(plugin, task))

    override fun runAsync(task: Runnable): TaskHandle = PaperTask(scheduler.runTaskAsynchronously(plugin, task))

    /** Runs [task] on the main thread once every tick, from the next one; the heartbeat of [MannaRuntime]. */
    fun runEveryTick(task: Runnable): TaskHandle = PaperTask(scheduler.runTaskTimer(plugin, task, 1L, 1L))

    override fun cancel(handle: TaskHandle) {
        (handle as? PaperTask)?.task?.cancel()
    }

    private class PaperTask(
        val task: BukkitTask,
    ) : TaskHandle
}
