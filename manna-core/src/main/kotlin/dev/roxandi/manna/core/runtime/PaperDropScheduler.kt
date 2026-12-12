package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropScheduler
import dev.roxandi.manna.api.TaskHandle
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitTask
import java.util.concurrent.CompletableFuture

internal interface RuntimeScheduler : DropScheduler {
    fun forPlayer(
        player: Player,
        task: Runnable,
    )

    fun runEveryTick(task: Runnable): TaskHandle

    fun <T : Any> readPlayers(read: (Player) -> T): CompletableFuture<List<T>>

    fun <T> readAt(
        at: Location,
        read: () -> T,
    ): CompletableFuture<T>
}

/**
 * The [DropScheduler] of Paper: one main thread owns every region, so the location only matters to Folia
 * (ARCHITECTURE section 6). The only class of Manna that touches the Bukkit scheduler.
 */
internal class PaperDropScheduler(
    private val plugin: Plugin,
) : RuntimeScheduler {
    private val scheduler get() = plugin.server.scheduler

    override fun forPlayer(
        player: Player,
        task: Runnable,
    ) {
        if (plugin.server.isPrimaryThread) task.run() else runGlobal(task)
    }

    override fun <T : Any> readPlayers(read: (Player) -> T): CompletableFuture<List<T>> =
        CompletableFuture.supplyAsync({ plugin.server.onlinePlayers.map(read) }) {
            if (plugin.server.isPrimaryThread) it.run() else runGlobal(it)
        }

    override fun <T> readAt(
        at: Location,
        read: () -> T,
    ): CompletableFuture<T> =
        if (plugin.server.isPrimaryThread) {
            CompletableFuture.completedFuture(read())
        } else {
            CompletableFuture.supplyAsync(read) { runAt(at, it) }
        }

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
    override fun runEveryTick(task: Runnable): TaskHandle = PaperTask(scheduler.runTaskTimer(plugin, task, 1L, 1L))

    override fun cancel(handle: TaskHandle) {
        (handle as? PaperTask)?.task?.cancel()
    }

    private class PaperTask(
        val task: BukkitTask,
    ) : TaskHandle
}
