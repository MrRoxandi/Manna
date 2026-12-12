package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.TaskHandle
import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.util.concurrent.CompletableFuture

/** Folia owns each location on its region thread. The global heartbeat does not own any region. */
internal class FoliaDropScheduler(
    private val plugin: Plugin,
) : RuntimeScheduler {
    override fun forPlayer(
        player: Player,
        task: Runnable,
    ) {
        if (plugin.server.isOwnedByCurrentRegion(player)) {
            task.run()
        } else {
            player.scheduler.execute(plugin, task, null, 1L)
        }
    }

    override fun <T : Any> readPlayers(read: (Player) -> T): CompletableFuture<List<T>> {
        val results =
            plugin.server.onlinePlayers.map { player ->
                val result = CompletableFuture<T?>()
                val retired = Runnable { result.complete(null) }
                val task =
                    Runnable {
                        runCatching { read(player) }
                            .onSuccess { result.complete(it) }
                            .onFailure { result.completeExceptionally(it) }
                    }
                if (!player.scheduler.execute(plugin, task, retired, 1L)) retired.run()
                result
            }
        return CompletableFuture.allOf(*results.toTypedArray()).thenApply { results.mapNotNull { it.getNow(null) } }
    }

    override fun <T> readAt(
        at: Location,
        read: () -> T,
    ): CompletableFuture<T> =
        if (plugin.server.isOwnedByCurrentRegion(at)) {
            CompletableFuture.completedFuture(read())
        } else {
            CompletableFuture.supplyAsync(read) { runAt(at, it) }
        }

    override fun runAt(
        location: Location,
        task: Runnable,
    ): TaskHandle = FoliaTask(plugin.server.regionScheduler.run(plugin, location) { task.run() })

    override fun runAtLater(
        location: Location,
        delayTicks: Long,
        task: Runnable,
    ): TaskHandle {
        if (delayTicks <= 0) return runAt(location, task)
        val regions = plugin.server.regionScheduler
        return FoliaTask(regions.runDelayed(plugin, location, { task.run() }, delayTicks))
    }

    override fun runGlobal(task: Runnable): TaskHandle =
        FoliaTask(plugin.server.globalRegionScheduler.run(plugin) { task.run() })

    override fun runAsync(task: Runnable): TaskHandle =
        FoliaTask(plugin.server.asyncScheduler.runNow(plugin) { task.run() })

    override fun runEveryTick(task: Runnable): TaskHandle =
        FoliaTask(plugin.server.globalRegionScheduler.runAtFixedRate(plugin, { task.run() }, 1L, 1L))

    override fun cancel(handle: TaskHandle) {
        (handle as? FoliaTask)?.task?.cancel()
    }

    private class FoliaTask(
        val task: ScheduledTask,
    ) : TaskHandle
}
