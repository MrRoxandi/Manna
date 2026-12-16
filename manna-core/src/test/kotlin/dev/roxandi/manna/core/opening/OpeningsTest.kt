// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.opening

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.carrier.Carriers
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.SnapshotCatalog
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.domain.OpeningMode
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.DropMachine
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.manna.engine.machine.OpeningRules
import dev.roxandi.manna.engine.machine.StepResult
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.damage.DamageSource
import org.bukkit.damage.DamageType
import org.bukkit.entity.Interaction
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.persistence.PersistentDataType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import kotlin.time.Duration.Companion.milliseconds

class OpeningsTest {
    private lateinit var server: ServerMock
    private lateinit var world: World
    private lateinit var openings: Openings
    private lateinit var alex: PlayerMock
    private lateinit var steve: PlayerMock
    private val clock = VirtualClock()
    private val drops = HashMap<DropId, ActiveDrop>()
    private val intents = mutableListOf<Intent>()
    private val events = mutableListOf<String>()
    private val catalog = SnapshotCatalog(EXAMPLES_COMPILED.snapshot!!, EXAMPLES_COMPILED.handlers)

    private val host =
        object : OpeningHost {
            override val drops get() = this@OpeningsTest.drops.values

            override fun drop(id: DropId): ActiveDrop? = this@OpeningsTest.drops[id]

            override fun input(
                id: DropId,
                input: DropInput,
            ): StepResult? {
                val drop = this@OpeningsTest.drops[id] ?: return null
                val result = DropMachine.step(drop.state, input, drop.context)
                drop.state = result.state
                intents += result.intents
                result.intents.filterIsInstance<Intent.FireEvent>().forEach {
                    events +=
                        it.event + (it.vars["reason"] ?: "")
                }
                openings.apply(drop, result.intents)
                return result
            }

            override fun onCoordinator(task: () -> Unit) = task()

            override fun forPlayer(
                player: org.bukkit.entity.Player,
                task: () -> Unit,
            ) = task()
        }

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        world = server.addSimpleWorld("world")
        openings = Openings(server, host, clock)
        server.pluginManager.registerEvents(openings, MockBukkit.createMockPlugin("Manna"))
        alex = server.addPlayer("Alex")
        steve = server.addPlayer("Steve")
        listOf(alex, steve).forEach { stand(it, 2.0) }
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    /** Puts [player] [distance] blocks south of the crate, looking at it. */
    private fun stand(
        player: PlayerMock,
        distance: Double,
        yaw: Float = 180f,
    ) {
        player.teleport(Location(world, 0.5, 63.0, 0.5 + distance, yaw, 0f))
    }

    private fun drop(
        mode: OpeningMode = OpeningMode.HOLD,
        time: Long = 1_000,
        require: Set<String> = setOf("look"),
        breakOn: Set<String> = setOf("damage", "leave", "look_away", "stand_up"),
        reset: Boolean = true,
        contest: String = "ignore",
        clicks: Int = 3,
    ): ActiveDrop {
        val type = EXAMPLES_COMPILED.snapshot!!.drops.getValue("common")
        val base = catalog.context(type)
        val rules =
            base.rules.copy(
                opening = OpeningRules(mode, time, 4, 35.0, require, breakOn, reset, contest, clicks, 250),
            )
        val drop =
            ActiveDrop(
                id = DropId("d"),
                type = type,
                context = base.copy(rules = rules, lootTotal = 1),
                typeHash = 0,
                point = DropPoint("world", 0.0, 64.0, 0.0),
                seed = 1,
                caller = "test",
                state =
                    DropState(
                        "d",
                        phase = DropPhase.LANDED,
                        unlocked = true,
                        since = clock.nowMillis,
                        deadline = null,
                    ),
            )
        drops[drop.id] = drop
        return drop
    }

    private fun click(player: PlayerMock) {
        val crate = world.spawn(Location(world, 0.5, 64.0, 0.5), Interaction::class.java)
        crate.persistentDataContainer.set(Carriers.KEY, PersistentDataType.STRING, "d")
        val event = PlayerInteractEntityEvent(player, crate, EquipmentSlot.HAND)
        server.pluginManager.callEvent(event)
        event.isCancelled shouldBe true
        crate.remove()
    }

    private fun ticks(count: Int) =
        repeat(count) {
            clock.advance(50.milliseconds)
            openings.tick()
        }

    @Test
    @Tag("R-OPEN-02")
    @Tag("R-OPEN-06")
    fun `holding near and looking at the crate opens it after the time`() {
        val drop = drop()
        click(alex)
        drop.state.phase shouldBe DropPhase.OPENING

        ticks(19)
        drop.state.phase shouldBe DropPhase.OPENING
        alex.activeBossBars().single().progress() shouldBe 0.95f
        ticks(1)
        (drop.state.phase >= DropPhase.REVEALING) shouldBe true
        drop.state.opener shouldBe "Alex"
        alex.activeBossBars().shouldBeEmpty()
    }

    @Test
    @Tag("R-OPEN-03")
    fun `damage breaks the hold and resets it`() {
        val drop = drop()
        click(alex)
        ticks(10)
        alex.activeBossBars().single().progress() shouldBe 0.5f
        server.pluginManager.callEvent(
            EntityDamageEvent(
                alex,
                EntityDamageEvent.DamageCause.FALL,
                DamageSource.builder(DamageType.FALL).build(),
                1.0,
            ),
        )

        drop.state.holds["Alex"] shouldBe 0L
        events.filter { it.startsWith("open_break") } shouldBe listOf("open_breakdamage")
        alex.activeBossBars().shouldBeEmpty()
        ticks(1)
        alex.activeBossBars().single().progress() shouldBe 0.05f
    }

    @Test
    @Tag("R-OPEN-03")
    fun `leaving the radius breaks the hold once, and with reset false the progress waits`() {
        val drop = drop(reset = false)
        click(alex)
        ticks(10)
        stand(alex, 8.0)
        ticks(5)
        drop.state.holds["Alex"] shouldBe 500L
        events.count { it.startsWith("open_break") } shouldBe 1
        alex.activeBossBars().shouldBeEmpty()

        stand(alex, 2.0)
        ticks(1)
        alex.activeBossBars().single().progress() shouldBe 0.55f
        ticks(9)
        (drop.state.phase >= DropPhase.REVEALING) shouldBe true
    }

    @Test
    @Tag("R-OPEN-02")
    @Tag("R-OPEN-03")
    fun `looking away more than look_angle breaks the hold`() {
        val drop = drop()
        click(alex)
        ticks(5)
        stand(alex, 2.0, yaw = 90f)
        ticks(1)

        drop.state.holds["Alex"] shouldBe 0L
        events.last() shouldBe "open_breaklook_away"
    }

    @Test
    @Tag("R-OPEN-02")
    fun `with sneak required standing up breaks the hold`() {
        val drop = drop(require = setOf("sneak"))
        click(alex)
        ticks(3)
        drop.state.holds["Alex"] shouldBe 0L
        events.last() shouldBe "open_breakstand_up"

        alex.isSneaking = true
        ticks(20)
        (drop.state.phase >= DropPhase.REVEALING) shouldBe true
    }

    @Test
    @Tag("R-OPEN-04")
    fun `with contest ignore two players hold on their own and the first opens`() {
        val drop = drop()
        click(alex)
        ticks(5)
        click(steve)
        ticks(15)

        (drop.state.phase >= DropPhase.REVEALING) shouldBe true
        drop.state.opener shouldBe "Alex"
    }

    @Test
    @Tag("R-OPEN-04")
    fun `with contest pause the progress stands while two players are near`() {
        val drop = drop(contest = "pause")
        click(alex)
        host.input(drop.id, DropInput.PlayersNear(mapOf("Alex" to 2.0, "Steve" to 2.0), clock.nowMillis))
        ticks(30)
        drop.state.holds["Alex"] shouldBe 0L

        host.input(drop.id, DropInput.PlayersNear(mapOf("Alex" to 2.0), clock.nowMillis))
        ticks(20)
        (drop.state.phase >= DropPhase.REVEALING) shouldBe true
    }

    @Test
    @Tag("R-OPEN-03")
    fun `a holder who quits leaves the hold`() {
        val drop = drop()
        click(alex)
        ticks(10)
        server.pluginManager.callEvent(
            PlayerQuitEvent(
                alex,
                net.kyori.adventure.text.Component
                    .empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED,
            ),
        )

        drop.state.holds["Alex"] shouldBe 0L
        events.last() shouldBe "open_breakleave"
    }

    @Test
    @Tag("R-OPEN-05")
    fun `clicks faster than min_interval do not count`() {
        val drop = drop(mode = OpeningMode.CLICKS, clicks = 3)
        click(alex)
        clock.advance(100.milliseconds)
        click(alex)
        drop.state.clicks["Alex"]?.count shouldBe 1

        clock.advance(300.milliseconds)
        click(alex)
        clock.advance(300.milliseconds)
        click(alex)
        (drop.state.phase >= DropPhase.REVEALING) shouldBe true
    }

    @Test
    @Tag("R-OPEN-01")
    fun `with mode none the first click opens, and the off hand or a foreign entity does nothing`() {
        val drop = drop(mode = OpeningMode.NONE)
        val crate = world.spawn(Location(world, 0.5, 64.0, 0.5), Interaction::class.java)
        crate.persistentDataContainer.set(Carriers.KEY, PersistentDataType.STRING, "d")
        server.pluginManager.callEvent(PlayerInteractEntityEvent(alex, crate, EquipmentSlot.OFF_HAND))
        val plain = world.spawn(Location(world, 0.5, 64.0, 0.5), Interaction::class.java)
        server.pluginManager.callEvent(PlayerInteractEntityEvent(alex, plain, EquipmentSlot.HAND))
        server.pluginManager.callEvent(PlayerInteractEntityEvent(alex, steve, EquipmentSlot.HAND))
        drop.state.phase shouldBe DropPhase.LANDED

        server.pluginManager.callEvent(PlayerInteractEntityEvent(alex, crate, EquipmentSlot.HAND))
        (drop.state.phase >= DropPhase.REVEALING) shouldBe true
        intents.filterIsInstance<Intent.OpenContainerFor>().single().player shouldBe "Alex"
    }

    @Test
    fun `a holder in another world or offline gets no progress, and clear hides the bars`() {
        val drop = drop()
        click(alex)
        click(steve)
        ticks(2)
        alex.teleport(server.addSimpleWorld("nether").spawnLocation)
        ticks(2)
        drop.state.holds["Alex"] shouldBe 0L
        drop.state.holds["Steve"] shouldBe 200L

        openings.clear()
        steve.activeBossBars().shouldBeEmpty()
    }
}
