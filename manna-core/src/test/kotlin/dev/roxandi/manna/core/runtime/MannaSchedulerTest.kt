// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.TaskHandle
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.papermc.paper.threadedregions.scheduler.AsyncScheduler
import io.papermc.paper.threadedregions.scheduler.EntityScheduler
import io.papermc.paper.threadedregions.scheduler.GlobalRegionScheduler
import io.papermc.paper.threadedregions.scheduler.RegionScheduler
import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitScheduler
import org.bukkit.scheduler.BukkitTask
import org.junit.jupiter.api.Test
import java.util.function.Consumer

class MannaSchedulerPaperTest {
    private val plugin = mockk<Plugin>()
    private val server = mockk<org.bukkit.Server>()
    private val bukkit = mockk<BukkitScheduler>()
    private val task = mockk<BukkitTask>(relaxed = true)
    private val scheduler = MannaScheduler(plugin, folia = false)

    init {
        every { plugin.server } returns server
        every { server.scheduler } returns bukkit
    }

    @Test
    fun `reload invalidates queued work but lets shutdown cleanup finish`() {
        val queued = mutableListOf<Runnable>()
        every { bukkit.runTask(plugin, capture(queued)) } returns task
        every { bukkit.runTaskLater(plugin, capture(queued), 5L) } returns task
        every { server.isPrimaryThread } returns false
        val seen = mutableListOf<String>()
        scheduler.runGlobal { seen += "stale" }
        scheduler.runAtLater(mockk(), 5L) { seen += "late" }
        scheduler.forPlayer(mockk()) { seen += "player" }
        scheduler.beginShutdown()
        scheduler.runGlobal { seen += "cleanup" }
        scheduler.close()
        queued.forEach(Runnable::run)
        seen shouldBe listOf("cleanup")
        scheduler.readPlayers { it.name }.isCancelled shouldBe true
    }

    @Test
    fun `failed Paper reads never publish partial player counts`() {
        every { server.isPrimaryThread } returns true
        every { server.onlinePlayers } returns listOf(mockk<Player>())
        scheduler.readPlayers<String> { error("permission failure") }.isCompletedExceptionally shouldBe true
    }

    @Test
    fun `player effects run inline on the main thread and hop to it otherwise`() {
        val player = mockk<Player>()
        every { server.isPrimaryThread } returns true
        val seen = mutableListOf<String>()
        scheduler.forPlayer(player) { seen += "inline" }
        every { server.isPrimaryThread } returns false
        val queued = mutableListOf<Runnable>()
        every { bukkit.runTask(plugin, capture(queued)) } returns task
        scheduler.forPlayer(player) { seen += "queued" }
        seen shouldBe listOf("inline")
        queued.single().run()
        seen shouldBe listOf("inline", "queued")
    }

    @Test
    fun `tick work keeps its exact delay on the Bukkit scheduler`() {
        val at = mockk<Location>()
        val callbacks = mutableListOf<Runnable>()
        every { bukkit.runTask(plugin, capture(callbacks)) } returns task
        every { bukkit.runTaskLater(plugin, capture(callbacks), 7L) } returns task
        every { bukkit.runTaskTimer(plugin, capture(callbacks), 1L, 1L) } returns task
        every { bukkit.runTaskAsynchronously(plugin, capture(callbacks)) } returns task
        val calls = mutableListOf<Int>()
        scheduler.runAt(at) { calls += 1 }
        scheduler.runAtLater(at, 0) { calls += 2 }
        scheduler.runAtLater(at, 7) { calls += 3 }
        scheduler.runGlobal { calls += 4 }
        val heartbeat = scheduler.runEveryTick { calls += 5 }
        scheduler.runAsync { calls += 6 }
        calls shouldBe emptyList()
        callbacks.forEach(Runnable::run)
        calls shouldBe listOf(1, 2, 3, 4, 5, 6)
        scheduler.cancel(heartbeat)
        scheduler.cancel(object : TaskHandle {})
        verify(exactly = 1) { task.cancel() }
    }

    @Test
    fun `the coordinator is the main thread and a foreign call is posted to it`() {
        every { server.isPrimaryThread } returns true
        scheduler.isCoordinatorThread() shouldBe true
        var ran = false
        scheduler.onCoordinator { ran = true }
        ran shouldBe true
        every { server.isPrimaryThread } returns false
        val queued = mutableListOf<Runnable>()
        every { bukkit.runTask(plugin, capture(queued)) } returns task
        scheduler.onCoordinator { ran = false }
        ran shouldBe true
        queued.single().run()
        ran shouldBe false
    }

    @Test
    fun `a disabled plugin cannot start a task and a stopped adapter closes quietly`() {
        every { plugin.isEnabled } returns false

        scheduler.cancel(scheduler.launch(kotlin.coroutines.EmptyCoroutineContext) {})
        scheduler.close()
    }

    @Test
    fun `a regional read on the owning thread answers at once`() {
        val at = mockk<Location>()
        every { server.isPrimaryThread } returns true
        scheduler.readAt(at) { "surface" }.join() shouldBe "surface"
    }
}

class MannaSchedulerFoliaTest {
    private val plugin = mockk<Plugin>()
    private val server = mockk<org.bukkit.Server>()
    private val regions = mockk<RegionScheduler>()
    private val global = mockk<GlobalRegionScheduler>()
    private val async = mockk<AsyncScheduler>()
    private val handle = mockk<ScheduledTask>(relaxed = true)
    private val callbacks = mutableListOf<Consumer<ScheduledTask>>()
    private val scheduler = MannaScheduler(plugin, folia = true)

    init {
        every { plugin.server } returns server
    }

    @Test
    fun `regional reads fan out before waiting and omit only retired entities`() {
        val players = List(3) { mockk<Player>() }
        val owner = mockk<EntityScheduler>()
        every { server.onlinePlayers } returns players
        players.forEachIndexed { index, player ->
            every { server.isOwnedByCurrentRegion(player) } returns false
            every { player.scheduler } returns owner
            every { player.name } returns "p$index"
        }
        val tasks = mutableListOf<Runnable>()
        val retired = mutableListOf<Runnable>()
        every { owner.execute(plugin, capture(tasks), capture(retired), 1L) } returns true
        val result = scheduler.readPlayers { it.name }
        tasks.size shouldBe 3
        tasks[2].run()
        retired[1].run()
        result.isDone shouldBe false
        tasks[0].run()
        result.join() shouldBe listOf("p0", "p2")
        val cancelled = scheduler.readPlayers { it.name }
        scheduler.close()
        cancelled.isCancelled shouldBe true
        tasks.last().run()
        verify(exactly = 1) { players[2].name }
    }

    @Test
    fun `player work follows the player across regions and runs inline only for the owner`() {
        val player = mockk<Player>()
        val owner = mockk<EntityScheduler>()
        val queued = mutableListOf<Runnable>()
        val retired = mutableListOf<Runnable>()
        every { player.scheduler } returns owner
        every { server.isOwnedByCurrentRegion(player) } returns false andThen true
        every { owner.execute(plugin, capture(queued), capture(retired), 1L) } returns true
        val seen = mutableListOf<String>()
        scheduler.forPlayer(player) { seen += "remote" }
        scheduler.forPlayer(player) { seen += "local" }
        seen shouldBe listOf("local")
        queued.single().run()
        seen shouldBe listOf("local", "remote")
    }

    @Test
    fun `a retired player runs its cleanup instead of the task`() {
        val player = mockk<Player>()
        val owner = mockk<EntityScheduler>()
        val queued = mutableListOf<Runnable>()
        val retired = mutableListOf<Runnable>()
        every { player.scheduler } returns owner
        every { server.isOwnedByCurrentRegion(player) } returns false
        every { owner.execute(plugin, capture(queued), capture(retired), 1L) } returns false
        var cleaned = false
        var ran = false
        scheduler.forPlayer(player, { cleaned = true }) { ran = true }
        ran shouldBe false
        cleaned shouldBe true
    }

    @Test
    fun `region work keeps its location and zero delay means the next tick`() {
        val at = mockk<Location>()
        every { server.regionScheduler } returns regions
        every { regions.run(plugin, at, capture(callbacks)) } returns handle
        every { regions.runDelayed(plugin, at, capture(callbacks), 7L) } returns handle
        val calls = mutableListOf<Int>()
        scheduler.runAt(at) { calls += 1 }
        scheduler.runAtLater(at, 0) { calls += 2 }
        scheduler.runAtLater(at, 7) { calls += 3 }
        calls shouldBe emptyList()
        callbacks.forEach { it.accept(handle) }
        calls shouldBe listOf(1, 2, 3)
    }

    @Test
    fun `global heartbeat and async work use their own schedulers and cancellation reaches only owned tasks`() {
        every { server.globalRegionScheduler } returns global
        every { server.asyncScheduler } returns async
        every { plugin.isEnabled } returns true
        every { global.run(plugin, capture(callbacks)) } returns handle
        every { global.runAtFixedRate(plugin, capture(callbacks), 1L, 1L) } returns handle
        var calls = 0
        scheduler.runGlobal { calls++ }
        val heartbeat = scheduler.runEveryTick { calls++ }
        callbacks.forEach { it.accept(handle) }
        calls shouldBe 2
        scheduler.cancel(heartbeat)
        scheduler.cancel(object : TaskHandle {})
        verify(exactly = 1) { handle.cancel() }
    }

    @Test
    fun `a broken region check is treated as not owned`() {
        every { server.isGlobalTickThread } throws UnsupportedOperationException()

        scheduler.isCoordinatorThread() shouldBe false
    }

    @Test
    fun `the global region thread is the only coordinator`() {
        every { server.isGlobalTickThread } returns true
        scheduler.isCoordinatorThread() shouldBe true
        every { server.isGlobalTickThread } returns false
        scheduler.isCoordinatorThread() shouldBe false
        every { server.globalRegionScheduler } returns global
        val queued = mutableListOf<Consumer<ScheduledTask>>()
        every { global.run(plugin, capture(queued)) } returns handle
        var ran = false
        scheduler.onCoordinator { ran = true }
        ran shouldBe false
        queued.single().accept(handle)
        ran shouldBe true
    }
}
