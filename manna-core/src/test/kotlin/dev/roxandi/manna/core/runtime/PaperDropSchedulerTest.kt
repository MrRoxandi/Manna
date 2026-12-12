package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.TaskHandle
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.plugin.PluginMock
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicInteger

class PaperDropSchedulerTest {
    private lateinit var server: ServerMock
    private lateinit var scheduler: PaperDropScheduler
    private val runs = AtomicInteger()
    private val task = Runnable { runs.incrementAndGet() }

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        val plugin: PluginMock = MockBukkit.createMockPlugin("Manna")
        scheduler = PaperDropScheduler(plugin)
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private val location get() = server.addSimpleWorld("world").spawnLocation

    @Test
    fun `player effects run inline on Paper and are queued from a worker`() {
        val player = server.addPlayer("Steve")
        scheduler.forPlayer(player, task)
        val worker = CompletableFuture.runAsync { scheduler.forPlayer(player, task) }
        worker.join()
        runs.get() shouldBe 1
        server.scheduler.performOneTick()
        runs.get() shouldBe 2
    }

    @Test
    fun `off thread terrain and player reads wait for the next main tick`() {
        val at = location
        server.addPlayer("Steve")
        val (terrain, players) =
            CompletableFuture
                .supplyAsync {
                    scheduler.readAt(at) { server.isPrimaryThread } to
                        scheduler.readPlayers { it.name to server.isPrimaryThread }
                }.join()
        terrain.isDone shouldBe false
        players.isDone shouldBe false
        server.scheduler.performOneTick()
        terrain.join() shouldBe true
        players.join() shouldBe listOf("Steve" to true)
    }

    @Test
    fun `runAt and runGlobal run on the next tick`() {
        scheduler.runAt(location, task)
        scheduler.runGlobal(task)
        runs.get() shouldBe 0

        server.scheduler.performOneTick()
        runs.get() shouldBe 2
    }

    @Test
    fun `runAtLater waits its ticks`() {
        scheduler.runAtLater(location, 5, task)

        server.scheduler.performTicks(4)
        runs.get() shouldBe 0
        server.scheduler.performTicks(1)
        runs.get() shouldBe 1
    }

    @Test
    fun `runAsync runs off the main thread`() {
        scheduler.runAsync(task)

        server.scheduler.performOneTick()
        server.scheduler.waitAsyncTasksFinished()
        runs.get() shouldBe 1
    }

    @Test
    fun `runEveryTick repeats until cancelled`() {
        val handle = scheduler.runEveryTick(task)

        server.scheduler.performTicks(3)
        runs.get() shouldBe 3
        scheduler.cancel(handle)
        server.scheduler.performTicks(3)
        runs.get() shouldBe 3
    }

    @Test
    fun `a cancelled task does not run and a foreign handle is ignored`() {
        scheduler.cancel(scheduler.runAtLater(location, 2, task))
        scheduler.cancel(object : TaskHandle {})

        server.scheduler.performTicks(3)
        runs.get() shouldBe 0
    }
}
