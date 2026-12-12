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
import org.junit.jupiter.api.Test
import java.util.function.Consumer

class FoliaDropSchedulerTest {
    private val plugin = mockk<Plugin>()
    private val regions = mockk<RegionScheduler>()
    private val global = mockk<GlobalRegionScheduler>()
    private val async = mockk<AsyncScheduler>()
    private val handle = mockk<ScheduledTask>(relaxed = true)
    private val callbacks = mutableListOf<Consumer<ScheduledTask>>()
    private val scheduler = FoliaDropScheduler(plugin)

    @Test
    fun `player effects follow the player across regions and run inline only for the owner`() {
        val player = mockk<Player>()
        val owner = mockk<EntityScheduler>()
        val queued = mutableListOf<Runnable>()
        every { player.scheduler } returns owner
        every { plugin.server.isOwnedByCurrentRegion(player) } returns false andThen true
        every { owner.execute(plugin, capture(queued), null, 1L) } returns true
        val seen = mutableListOf<String>()
        scheduler.forPlayer(player) { seen += "remote" }
        scheduler.forPlayer(player) { seen += "local" }
        seen shouldBe listOf("local")
        queued.single().run()
        seen shouldBe listOf("local", "remote")
    }

    @Test
    fun `player reads wait for owners and omit retired or disconnected players`() {
        val online = mockk<Player>()
        val retired = mockk<Player>()
        val gone = mockk<Player>()
        val owner = mockk<EntityScheduler>()
        val tasks = mutableListOf<Runnable>()
        val cancelled = mutableListOf<Runnable>()
        every { plugin.server.onlinePlayers } returns listOf(online, retired, gone)
        every { online.scheduler } returns owner
        every { retired.scheduler } returns owner
        every { gone.scheduler } returns owner
        every { owner.execute(plugin, capture(tasks), capture(cancelled), 1L) } returnsMany listOf(true, true, false)
        every { online.name } returns "Alex"
        val result = scheduler.readPlayers { it.name }
        result.isDone shouldBe false
        cancelled[1].run()
        result.isDone shouldBe false
        tasks.first().run()
        result.join() shouldBe listOf("Alex")
    }

    @Test
    fun `region reads complete only on their owning thread and propagate failures`() {
        val at = mockk<Location>()
        every { plugin.server.regionScheduler } returns regions
        every { plugin.server.isOwnedByCurrentRegion(at) } returns false
        every { regions.run(plugin, at, capture(callbacks)) } returns handle
        val read = scheduler.readAt(at) { "surface" }
        val failed = scheduler.readAt(at) { error("world unloaded") }
        read.isDone shouldBe false
        callbacks.forEach { it.accept(handle) }
        read.join() shouldBe "surface"
        failed.isCompletedExceptionally shouldBe true
        every { plugin.server.isOwnedByCurrentRegion(at) } returns true
        scheduler.readAt(at) { "local" }.join() shouldBe "local"
        callbacks.size shouldBe 2
    }

    @Test
    fun `region work keeps its location and zero delay means next tick`() {
        val at = mockk<Location>()
        every { plugin.server.regionScheduler } returns regions
        every { regions.run(plugin, at, capture(callbacks)) } returns handle
        every { regions.runDelayed(plugin, at, capture(callbacks), 7L) } returns handle
        val calls = mutableListOf<Int>()
        scheduler.runAt(at) { calls += 1 }
        scheduler.runAtLater(at, 0) { calls += 2 }
        scheduler.runAtLater(at, 7) { calls += 3 }
        calls.size shouldBe 0
        callbacks.forEach { it.accept(handle) }
        calls shouldBe listOf(1, 2, 3)
    }

    @Test
    fun `global heartbeat and async work use separate schedulers and cancellation reaches only owned tasks`() {
        every { plugin.server.globalRegionScheduler } returns global
        every { plugin.server.asyncScheduler } returns async
        every { global.run(plugin, capture(callbacks)) } returns handle
        every { global.runAtFixedRate(plugin, capture(callbacks), 1L, 1L) } returns handle
        every { async.runNow(plugin, capture(callbacks)) } returns handle
        var calls = 0
        scheduler.runGlobal { calls++ }
        val heartbeat = scheduler.runEveryTick { calls++ }
        scheduler.runAsync { calls++ }
        callbacks.forEach { it.accept(handle) }
        calls shouldBe 3
        scheduler.cancel(heartbeat)
        scheduler.cancel(object : TaskHandle {})
        verify(exactly = 1) { handle.cancel() }
    }
}
