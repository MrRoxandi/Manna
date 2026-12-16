// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.carrier.RecordingCarrierWorld
import dev.roxandi.manna.core.container.LootItems
import dev.roxandi.manna.core.sqlite
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.core.storage.MannaDatabase
import dev.roxandi.manna.core.storage.StoredDrop
import dev.roxandi.manna.engine.domain.DespawnRule
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.manna.engine.domain.Leftover
import dev.roxandi.manna.engine.domain.MannaSnapshot
import dev.roxandi.manna.engine.domain.PickWeight
import dev.roxandi.manna.engine.domain.ScheduleDef
import dev.roxandi.manna.engine.domain.ScheduleLimits
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.RevealStep
import dev.roxandi.manna.engine.machine.RevealedItem
import dev.roxandi.manna.engine.schedule.ScheduleState
import dev.roxandi.manna.engine.schedule.SpawnRequest
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Location
import org.bukkit.entity.Item
import org.bukkit.event.world.ChunkUnloadEvent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.plugin.PluginMock
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class MannaCoreTest {
    @TempDir
    lateinit var dir: Path

    private lateinit var server: ServerMock
    private lateinit var plugin: PluginMock
    private val clock = VirtualClock()
    private val point = DropPoint("world", 0.0, 64.0, 0.0)
    private val cores = mutableListOf<MannaCore>()

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        plugin = MockBukkit.createMockPlugin("Manna")
    }

    @AfterEach
    fun tearDown() {
        cores.forEach(MannaCore::stop)
        MockBukkit.unmock()
    }

    /** The examples without the conditions of their types: the tests spawn with nobody online. */
    private val free =
        EXAMPLES_COMPILED.snapshot!!.let { base ->
            base.copy(drops = base.drops.mapValues { (_, type) -> type.copy(conditions = emptyList()) })
        }

    private fun core(
        snapshot: MannaSnapshot = free,
        database: MannaDatabase = sqlite(dir),
        points: PointSource = PointSource { _, _ -> CompletableFuture.completedFuture(point) },
    ): MannaCore =
        MannaCore(
            plugin = plugin,
            snapshot = snapshot,
            handlers = EXAMPLES_COMPILED.handlers,
            database = database,
            clock = clock,
            restartAt = { null },
            points = points,
            carrierWorld = RecordingCarrierWorld(server),
            load = LoadMeter({ 20.0 }, { 5.0 }),
        ).also { cores += it }

    /** Stops [core] as the server does and forgets it. */
    private fun restart(core: MannaCore) {
        core.stop()
        cores -= core
    }

    private fun request(type: String = "common") = SpawnRequest(type, "schedule:test", clock.nowMillis)

    @Test
    @Tag("R-PERS-02")
    @Tag("R-PERS-03")
    fun `a drop outlives an unload and a load of the plugin with its timers and the time off subtracted`() {
        val first = core()
        first.start(emptyList(), emptyMap())
        first.spawn(request())
        val before = first.manager.drops.single()
        val id = before.id
        val savedDeadline = before.state.deadline!!
        restart(first)

        clock.advance(30.minutes)
        val second = core()
        val stored = second.store.read { it.loadActive() to it.loadSchedules() }.get()
        second.start(stored.first, stored.second)

        val after = second.manager.find(id).shouldNotBeNull()
        after.state.phase shouldBe before.state.phase
        after.seed shouldBe before.seed
        after.point shouldBe point
        after.state.deadline shouldBe savedDeadline + 30.minutes.inWholeMilliseconds
    }

    @Test
    @Tag("R-PERS-02")
    @Tag("R-TIME-03")
    fun `S-07 at the storage level - a restart in revealing keeps the revealed items and the plan`() {
        val now = clock.nowMillis
        val item =
            RevealedItem(RevealStep(at = 0, slot = 4, itemIndex = 0, itemName = "diamond", amount = 3), now - 500)
        val revealing =
            DropState(
                id = "common-s07",
                phase = DropPhase.REVEALING,
                since = now - 1_000,
                createdAt = now - 60_000,
                deadline = now + 2_000,
                unlocked = true,
                revealed = 1,
                revealedSlots = mapOf(4 to item),
                revealDue = listOf(now - 500, now + 2_000),
                nextStep = 1,
                opener = "Steve",
            )
        val database = sqlite(dir)
        database.saveDrops(listOf(StoredDrop(revealing, "common", 0, point, 77, "schedule:test", now)))
        clock.advance(5.minutes)

        val core = core(database = database)
        core.start(database.loadActive(), emptyMap())

        val restored =
            core.manager
                .find(DropId("common-s07"))
                .shouldNotBeNull()
                .state
        restored.revealedSlots shouldBe mapOf(4 to item)
        restored.revealed shouldBe 1
        restored.nextStep shouldBe 1
        restored.opener shouldBe "Steve"
        restored.revealDue shouldBe listOf(now - 500 + 300_000, now + 2_000 + 300_000)
    }

    @Test
    @Tag("R-LOOT-01")
    @Tag("R-TIME-03")
    @Tag("S-07")
    fun `the loot is rolled on landing, stored, and neither rerolled nor given twice after a restart`() {
        val first = core()
        first.start(emptyList(), emptyMap())
        first.spawn(request())
        val drop = first.manager.drops.single()
        drop.loot shouldBe null
        repeat(3) {
            clock.advance(3.minutes)
            first.manager.wake(drop.id)
        }
        drop.state.phase shouldBe DropPhase.LANDED
        val loot = drop.loot.shouldNotBeNull()
        drop.context.lootTotal shouldBe loot.items.size
        drop.context.revealSteps
            .map { it.itemIndex }
            .sorted() shouldBe loot.items.map { it.index }
        first.manager.input(drop.id, DropInput.ContainerOpened("Steve", clock.nowMillis))
        clock.advance(1.minutes)
        first.manager.wake(drop.id)
        val slot =
            drop.state.revealedSlots.keys
                .first()
        val taken =
            drop.state.revealedSlots
                .getValue(slot)
                .step.itemIndex
        drop.takenBy[taken] =
            dev.roxandi.manna.core.storage
                .Taken("Steve", clock.nowMillis)
        first.manager.input(drop.id, DropInput.TakeAttempt("Steve", slot, "left", clock.nowMillis))
        restart(first)

        val second = core()
        val stored = second.store.read { it.loadActive() to it.loadSchedules() }.get()
        second.start(stored.first, stored.second)

        val after = second.manager.find(drop.id).shouldNotBeNull()
        after.loot.shouldNotBeNull().items shouldBe loot.items
        after.context.revealSteps shouldBe drop.context.revealSteps
        after.takenBy.keys shouldBe setOf(taken)
        after.state.revealedSlots.values
            .map { it.step.itemIndex } shouldNotContain taken
    }

    @Test
    @Tag("R-DROP-09")
    @Tag("S-14")
    fun `a reload leaves a living drop on its type, even one the new content lacks, and new drops use the new one`() {
        val first = core()
        first.start(emptyList(), emptyMap())
        first.spawn(request())
        val live = first.manager.drops.associateBy { it.id.value }
        val born = live.values.single()
        restart(first)

        val renamed =
            free.copy(
                drops =
                    free.drops
                        .filterKeys { it != "common" }
                        .plus("rare" to free.drops.getValue("rare").copy(name = "<white>Renamed")),
            )
        val second = core(renamed)
        val stored = second.store.read { it.loadActive() to it.loadSchedules() }.get()
        second.start(stored.first, stored.second, pinned = live)

        val kept = second.manager.find(born.id).shouldNotBeNull()
        kept.type shouldBe born.type
        kept.state.isEnded shouldBe false
        second.spawn(request("common"))
        second.manager.size shouldBe 1
        second.spawn(request("rare"))
        second.manager.drops.map { it.type.name } shouldContain "<white>Renamed"
    }

    @Test
    @Tag("R-COND-02")
    @Tag("R-DESP-01")
    @Tag("S-11")
    fun `a storm drop starts in thunder and stays after the weather clears with one player`() {
        val world = server.addSimpleWorld("world")
        val core = core(EXAMPLES_COMPILED.snapshot!!)
        core.start(emptyList(), emptyMap())
        server.addPlayer("Steve")

        core.spawn(request("storm"))
        core.manager.size shouldBe 0

        world.setStorm(true)
        world.isThundering = true
        core.spawn(request("storm"))
        val drop = core.manager.drops.single()
        core.checks.check(drop.id)
        drop.state.isEnded shouldBe false

        clock.advance(30.seconds)
        core.manager.wake(drop.id)
        drop.state.phase shouldBe DropPhase.LANDED

        world.isThundering = false
        core.checks.check(drop.id)
        drop.state.isEnded shouldBe false

        clock.advance(20.seconds)
        core.manager.wake(drop.id)
        drop.state.unlocked shouldBe true
    }

    @Test
    @Tag("R-COND-02")
    @Tag("R-DESP-01")
    fun `an immediate forced storm drop stays available in clear weather`() {
        server.addSimpleWorld("world")
        val core = core(EXAMPLES_COMPILED.snapshot!!)
        core.start(emptyList(), emptyMap())
        server.addPlayer("Steve")

        core.start(request("storm"), at = point, force = true, now = true)
        val drop = core.manager.drops.single()
        core.checks.check(drop.id)
        drop.state.phase shouldBe DropPhase.LANDED
    }

    @Test
    @Tag("R-NTF-01")
    @Tag("R-DROP-10")
    fun `an unclaimed stock crate tells players that it expired`() {
        server.addSimpleWorld("world")
        val core = core(EXAMPLES_COMPILED.snapshot!!)
        core.start(emptyList(), emptyMap())
        val player = server.addPlayer("Steve")
        core.start(request("storm"), at = point, force = true, now = true)
        val drop = core.manager.drops.single()

        clock.advance(10.minutes)
        core.manager.wake(drop.id)

        drop.state.endReason?.key shouldBe "expired"
        val messages =
            generateSequence { player.nextComponentMessage() }
                .map(PlainTextComponentSerializer.plainText()::serialize)
                .toList()
        messages shouldContain "Storm cargo has expired."
    }

    @Test
    @Tag("R-SCH-08")
    fun `a paused schedule stays paused after a restart`() {
        val snapshot = withSchedules(maxActive = 100, "a")
        val first = core(snapshot)
        first.start(emptyList(), emptyMap())
        first.schedules.change("a", ScheduleState::pause) shouldBe true
        first.schedules.change("missing", ScheduleState::pause) shouldBe false
        restart(first)

        val second = core(snapshot)
        second.start(emptyList(), second.store.read { it.loadSchedules() }.get())

        second.schedules.states
            .getValue("a")
            .paused shouldBe true
    }

    @Test
    @Tag("R-PERF-02")
    fun `two schedules firing in one tick into one free place create one drop`() {
        val core = core(withSchedules(maxActive = 1, "a", "b"))
        core.start(emptyList(), emptyMap())
        clock.advance(10.minutes)

        core.runtime.tick()

        core.manager.size shouldBe 1
    }

    @Test
    fun `the heartbeat writes the batch every storage flush`() {
        val core = core()
        core.start(emptyList(), emptyMap())
        core.spawn(request())
        core.store.save(
            core.manager.drops
                .single()
                .stored(clock.nowMillis),
        )

        core.runtime.tick()

        core.store.pending shouldBe 0
    }

    @Test
    fun `a firing without a point or without the type creates nothing`() {
        val core = core(points = { _, _ -> CompletableFuture.completedFuture(null) })
        core.start(emptyList(), emptyMap())

        core.spawn(request())
        core.spawn(request("missing"))

        core.manager.size shouldBe 0
    }

    @Test
    fun `a refused firing creates nothing`() {
        val core = core()
        core.start(emptyList(), emptyMap())

        core.spawn(request("legendary"))
        core.spawn(request("legendary"))

        core.manager.size shouldBe 1
    }

    /** Wakes [drop] until it has landed. */
    private fun land(
        core: MannaCore,
        drop: ActiveDrop,
    ) {
        repeat(LANDING_WAKES) {
            if (drop.state.phase >= DropPhase.LANDED) return
            clock.advance(1.minutes)
            core.manager.wake(drop.id)
        }
        error("drop ${drop.id} did not land")
    }

    private fun typed(
        id: String,
        change: (DropType) -> DropType,
    ): MannaSnapshot = free.copy(drops = free.drops + (id to change(free.drops.getValue(id))))

    @Test
    @Tag("R-DESP-03")
    @Tag("S-08")
    fun `S-08 the rest of a carry_over drop joins the next drop of its type once, across a restart`() {
        val first = core()
        first.start(emptyList(), emptyMap())
        first.spawn(request("legendary"))
        val ended = first.manager.drops.single()
        land(first, ended)
        val left = ended.loot.shouldNotBeNull().items
        first.manager.stop(ended.id)
        restart(first)

        val second = core()
        second.start(emptyList(), emptyMap(), second.store.read { it.loadCarried() }.get())
        second.spawn(request("legendary"))
        val next = second.manager.drops.single()
        land(second, next)
        val items = next.loot.shouldNotBeNull().items
        items.takeLast(left.size).map { it.itemId to it.amount } shouldBe left.map { it.itemId to it.amount }
        items.map { it.index } shouldBe items.indices.toList()
        next.context.lootTotal shouldBe items.size
        restart(second)

        val third = core()
        third.store
            .read { it.loadCarried() }
            .get()["legendary"]
            .orEmpty() shouldBe emptyList()
    }

    @Test
    @Tag("R-DESP-03")
    @Tag("R-DESP-05")
    fun `a discarded rest never comes back and the day counts the drop`() {
        val core = core()
        core.start(emptyList(), emptyMap())
        core.spawn(request())
        val drop = core.manager.drops.single()
        land(core, drop)
        core.manager.stop(drop.id)

        drop.takenBy.values
            .map { it.player }
            .toSet() shouldBe setOf(DropManager.GONE_DISCARDED)
        core.store.flush().get()
        core.store.read { it.loadCarried() }.get() shouldBe emptyMap()
        val day =
            core.store
                .read { it.stats() }
                .get()
                .single()
        day.typeId shouldBe "common"
        day.spawned shouldBe 1
        day.looted shouldBe 0
        day.itemsTaken shouldBe 0
    }

    @Test
    @Tag("R-DESP-03")
    fun `drop_ground throws the rest at the crate without the mark`() {
        val world = server.addSimpleWorld("world")
        val core = core(typed("common") { it.copy(leftover = Leftover.DROP_GROUND) })
        core.start(emptyList(), emptyMap())
        core.spawn(request())
        val drop = core.manager.drops.single()
        land(core, drop)
        core.manager.stop(drop.id)

        val thrown = world.entities.filterIsInstance<Item>()
        thrown.size shouldBe drop.loot!!.items.count { it.reward == null }
        thrown.forEach { LootItems.origin(it.itemStack) shouldBe null }
    }

    @Test
    @Tag("R-DESP-02")
    fun `idle ends a landed drop no one came near`() {
        val world = server.addSimpleWorld("world")
        // Keep the example's online < 2 rule false without adding a nearby player.
        server.addPlayer("Alex").teleport(Location(world, 500.0, 64.0, 0.0))
        val core =
            core(
                typed("common") { type ->
                    val landed = type.phases.landed.copy(maxWait = QDuration.ofMillis(45.minutes.inWholeMilliseconds))
                    type.copy(phases = type.phases.copy(landed = landed))
                },
            )
        core.start(emptyList(), emptyMap())
        core.spawn(request())
        val drop = core.manager.drops.single()
        land(core, drop)
        val steve = server.addPlayer("Steve")
        steve.teleport(Location(world, 0.0, 64.0, 0.0))

        core.checks.check(drop.id)
        clock.advance(16.minutes)
        core.checks.check(drop.id)
        drop.state.endReason shouldBe null
        drop.state.isEnded shouldBe false

        steve.teleport(Location(world, 500.0, 64.0, 0.0))
        clock.advance(16.minutes)
        core.checks.check(drop.id)
        drop.state.endReason?.key shouldBe "despawn:idle"
        core.manager.find(drop.id) shouldBe null
        core.checks.check(drop.id)
    }

    @Test
    @Tag("R-DESP-02")
    fun `with on_chunk_unload the unload of its chunk ends the drop`() {
        val world = server.addSimpleWorld("world")
        val core =
            core(
                typed("common") { type ->
                    type.copy(despawn = type.despawn + DespawnRule(null, 0, null, null, null, null, "despawn"))
                },
            )
        core.start(emptyList(), emptyMap())
        core.spawn(request())
        val drop = core.manager.drops.single()

        core.checks.onChunkUnload(ChunkUnloadEvent(world.getChunkAt(5, 5)))
        drop.state.isEnded shouldBe false
        core.checks.onChunkUnload(ChunkUnloadEvent(world.getChunkAt(0, 0)))
        drop.state.endReason?.key shouldBe "despawn:on_chunk_unload"
    }

    private fun withSchedules(
        maxActive: Int,
        vararg ids: String,
    ): MannaSnapshot {
        val base = free
        val schedules =
            ids.associateWith { id ->
                ScheduleDef(
                    id = id,
                    enabled = true,
                    every = Interval.Fixed(QDuration.ofMillis(600_000)),
                    cron = null,
                    windows = emptyList(),
                    days = emptyList(),
                    pick = mapOf("common" to PickWeight.Fixed(1.0)),
                    conditions = emptyList(),
                    limits = ScheduleLimits(null, null, null, null),
                    onFail = "skip",
                    catchUp = "skip",
                    priority = 0,
                )
            }
        return base.copy(config = base.config.copy(maxActive = maxActive), schedules = schedules)
    }

    private companion object {
        const val LANDING_WAKES = 30
    }
}
