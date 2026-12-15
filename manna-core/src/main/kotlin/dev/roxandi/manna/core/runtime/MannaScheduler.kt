// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import com.github.shynixn.mccoroutine.folia.asyncDispatcher
import com.github.shynixn.mccoroutine.folia.entityDispatcher
import com.github.shynixn.mccoroutine.folia.globalRegionDispatcher
import com.github.shynixn.mccoroutine.folia.regionDispatcher
import com.github.shynixn.mccoroutine.folia.scope
import dev.roxandi.manna.api.DropScheduler
import dev.roxandi.manna.api.TaskHandle
import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import org.bukkit.Location
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitTask
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.launch as scopeLaunch

/**
 * The one [DropScheduler] of Manna on top of MCCoroutine Folia (Q-91). MCCoroutine drives both platforms: on Folia its
 * dispatchers own the region and entity threads, on Paper they fall back to the server thread and the Bukkit scheduler.
 * Tick-exact delays stay on the native schedulers, because a coroutine `delay` is wall-clock milliseconds and would
 * drift from the server ticks under load (ARCHITECTURE section 6).
 */
internal interface RuntimeScheduler : DropScheduler {
    /** True on a server without region threads, where the Bukkit scheduler owns the single main thread. */
    val isPaper: Boolean

    /** Runs [task] on the thread of [player]; [retired] runs when the player or its scheduler is gone. */
    fun forPlayer(
        player: Player,
        retired: (() -> Unit)? = null,
        task: Runnable,
    )

    /** Runs [task] once every server tick on the owner of the global state. */
    fun runEveryTick(task: Runnable): TaskHandle

    /** True when the calling thread may change the drops: the Paper main thread or the Folia global region thread. */
    fun isCoordinatorThread(): Boolean

    /** Runs [task] on the coordinator thread now, or on the next task of its region; the single writer of the drops. */
    fun onCoordinator(task: () -> Unit) {
        if (isCoordinatorThread()) task() else runGlobal(task)
    }

    fun <T : Any> readPlayers(read: (Player) -> T): CompletableFuture<List<T>>

    fun <T> readAt(
        at: Location,
        read: () -> T,
    ): CompletableFuture<T>

    /** Starts [block] in the scope owned by this runtime; [close] cancels it. */
    fun launch(
        context: CoroutineContext,
        block: suspend CoroutineScope.() -> Unit,
    ): TaskHandle

    /** Reads or changes [entity] on the thread that owns it (MCCoroutine entity dispatcher). */
    suspend fun <T> onEntity(
        entity: Entity,
        block: () -> T,
    ): T

    /** Reads or changes the region of [location] (MCCoroutine region dispatcher). */
    suspend fun <T> at(
        location: Location,
        block: () -> T,
    ): T

    /** Cancels the tasks of this runtime; the plugin session of MCCoroutine stays alive for the next core. */
    fun close()

    fun beginShutdown()
}

/**
 * The only class of Manna that touches a scheduler (R-ARCH-07). A scheduler call from any other class goes through
 * this adapter, and every switch of thread goes through an MCCoroutine dispatcher.
 */
@Suppress("TooManyFunctions") // one small function per scheduler operation and per dispatcher
internal class MannaScheduler(
    private val plugin: Plugin,
    folia: Boolean = foliaLoaded(plugin),
) : RuntimeScheduler {
    override val isPaper: Boolean = !folia

    @Volatile
    private var closed = false

    @Volatile
    private var shuttingDown = false
    private val reads = ConcurrentHashMap.newKeySet<CompletableFuture<*>>()

    // Only cleanup posted synchronously by stop may outlive this runtime.
    @Volatile
    private var cleanupThread: Thread? = null

    private fun guarded(task: Runnable): Runnable =
        if (cleanupThread === Thread.currentThread()) task else Runnable { if (!shuttingDown) task.run() }

    override fun beginShutdown() {
        shuttingDown = true
        reads.forEach { it.cancel(false) }
        cleanupThread = Thread.currentThread()
    }

    override fun onCoordinator(task: () -> Unit) {
        if (!shuttingDown || cleanupThread === Thread.currentThread()) super.onCoordinator(task)
    }

    /** The regionised API exists on Paper too, so the platform check decides which native call keeps tick semantics. */
    private val sessionScope =
        lazy {
            val parent = plugin.scope.coroutineContext[Job]
            CoroutineScope(plugin.scope.coroutineContext + SupervisorJob(parent))
        }

    private val server get() = plugin.server

    override fun isCoordinatorThread(): Boolean =
        if (isPaper) server.isPrimaryThread else runCatching { server.isGlobalTickThread }.getOrDefault(false)

    override fun forPlayer(
        player: Player,
        retired: (() -> Unit)?,
        task: Runnable,
    ) {
        val work = guarded(task)
        if (isPaper) {
            if (server.isPrimaryThread) work.run() else server.scheduler.runTask(plugin, work)
            return
        }
        if (server.isOwnedByCurrentRegion(player)) {
            work.run()
            return
        }
        val gone = guarded { retired?.invoke() }
        if (!player.scheduler.execute(plugin, work, gone, 1L)) gone.run()
    }

    override fun <T : Any> readPlayers(read: (Player) -> T): CompletableFuture<List<T>> {
        val result = CompletableFuture<List<T>>()
        reads.add(result)
        result.whenComplete { _, _ -> reads.remove(result) }
        if (shuttingDown) result.cancel(false)
        if (result.isDone) return result
        if (isPaper) {
            onCoordinator { completeRead(result) { server.onlinePlayers.map(read) } }
        } else {
            val answers =
                server.onlinePlayers.map { player ->
                    val answer = CompletableFuture<T?>()
                    forPlayer(player, { answer.complete(null) }) {
                        if (!result.isDone) completeRead(answer) { read(player) }
                    }
                    answer
                }
            CompletableFuture.allOf(*answers.toTypedArray()).whenComplete { _, error ->
                if (error == null) {
                    result.complete(answers.mapNotNull { it.getNow(null) })
                } else {
                    result.completeExceptionally(error)
                }
            }
        }
        return result
    }

    @Suppress("TooGenericExceptionCaught")
    private fun <T> completeRead(
        result: CompletableFuture<T>,
        read: () -> T,
    ) {
        try {
            result.complete(read())
        } catch (failure: Exception) {
            result.completeExceptionally(failure)
        }
    }

    override fun <T> readAt(
        at: Location,
        read: () -> T,
    ): CompletableFuture<T> =
        if (owns(at)) {
            CompletableFuture.completedFuture(read())
        } else {
            future { at(at) { read() } }
        }

    override fun runAt(
        location: Location,
        task: Runnable,
    ): TaskHandle =
        if (isPaper) {
            PaperTask(server.scheduler.runTask(plugin, guarded(task)))
        } else {
            val work = guarded(task)
            FoliaTask(server.regionScheduler.run(plugin, location) { work.run() })
        }

    override fun runAtLater(
        location: Location,
        delayTicks: Long,
        task: Runnable,
    ): TaskHandle {
        if (delayTicks <= 0) return runAt(location, task)
        return if (isPaper) {
            PaperTask(server.scheduler.runTaskLater(plugin, guarded(task), delayTicks))
        } else {
            val work = guarded(task)
            FoliaTask(server.regionScheduler.runDelayed(plugin, location, { work.run() }, delayTicks))
        }
    }

    override fun runGlobal(task: Runnable): TaskHandle =
        if (isPaper) {
            PaperTask(server.scheduler.runTask(plugin, guarded(task)))
        } else {
            val work = guarded(task)
            FoliaTask(server.globalRegionScheduler.run(plugin) { work.run() })
        }

    override fun runAsync(task: Runnable): TaskHandle =
        if (isPaper) {
            PaperTask(server.scheduler.runTaskAsynchronously(plugin, guarded(task)))
        } else {
            launch(plugin.asyncDispatcher) { task.run() }
        }

    override fun runEveryTick(task: Runnable): TaskHandle =
        if (isPaper) {
            PaperTask(server.scheduler.runTaskTimer(plugin, guarded(task), 1L, 1L))
        } else {
            val work = guarded(task)
            FoliaTask(server.globalRegionScheduler.runAtFixedRate(plugin, { work.run() }, 1L, 1L))
        }

    override fun launch(
        context: CoroutineContext,
        block: suspend CoroutineScope.() -> Unit,
    ): TaskHandle {
        if (shuttingDown || !plugin.isEnabled) return CancelledTask
        return CoroutineTask(sessionScope.value.scopeLaunch(context, CoroutineStart.DEFAULT, block))
    }

    override suspend fun <T> onEntity(
        entity: Entity,
        block: () -> T,
    ): T {
        if (!isPaper && server.isOwnedByCurrentRegion(entity)) return block()
        return withContext(plugin.entityDispatcher(entity)) { block() }
    }

    override suspend fun <T> at(
        location: Location,
        block: () -> T,
    ): T {
        if (owns(location)) return block()
        return withContext(plugin.regionDispatcher(location)) { block() }
    }

    override fun cancel(handle: TaskHandle) {
        when (handle) {
            is FoliaTask -> handle.task.cancel()
            is PaperTask -> handle.task.cancel()
            is CoroutineTask -> handle.job.cancel()
            else -> Unit
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        shuttingDown = true
        cleanupThread = null
        reads.forEach { it.cancel(false) }
        if (sessionScope.isInitialized()) sessionScope.value.cancel("Manna runtime stopped")
    }

    /** A location is readable here when this thread already owns its region (Folia) or is the only thread (Paper). */
    private fun owns(location: Location): Boolean =
        if (isPaper) {
            server.isPrimaryThread
        } else {
            runCatching {
                server.isOwnedByCurrentRegion(
                    location,
                )
            }.getOrDefault(false)
        }

    /**
     * Starts [work] in the runtime scope and completes a future with its answer. A cancellation cancels the future
     * instead of being reported as a failure (the rules of structured concurrency), so no waiter hangs on it.
     */
    @Suppress("TooGenericExceptionCaught") // a failed coroutine becomes a failed future
    private fun <T> future(work: suspend CoroutineScope.() -> T): CompletableFuture<T> {
        val result = CompletableFuture<T>()
        val handle =
            launch(plugin.asyncDispatcher) {
                try {
                    result.complete(work())
                } catch (cancelled: CancellationException) {
                    result.cancel(false)
                    throw cancelled
                } catch (failure: Throwable) {
                    result.completeExceptionally(failure)
                }
            }
        if (handle === CancelledTask) result.cancel(false)
        if (handle is CoroutineTask) {
            handle.job.invokeOnCompletion { if (it is CancellationException) result.cancel(false) }
            result.whenComplete { _, _ -> if (result.isCancelled) handle.job.cancel() }
        }
        return result
    }

    private class FoliaTask(
        val task: ScheduledTask,
    ) : TaskHandle

    private class PaperTask(
        val task: BukkitTask,
    ) : TaskHandle

    private class CoroutineTask(
        val job: Job,
    ) : TaskHandle

    private object CancelledTask : TaskHandle

    private companion object {
        fun foliaLoaded(plugin: Plugin): Boolean =
            runCatching { Class.forName("io.papermc.paper.threadedregions.RegionizedServer") }.isSuccess
    }
}
