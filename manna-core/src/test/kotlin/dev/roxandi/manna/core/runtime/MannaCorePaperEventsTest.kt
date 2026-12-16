// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.EndReason
import dev.roxandi.manna.api.Phase
import dev.roxandi.manna.api.event.MannaDropCreateEvent
import dev.roxandi.manna.api.event.MannaDropCreatedEvent
import dev.roxandi.manna.api.event.MannaDropEndEvent
import dev.roxandi.manna.api.event.MannaDropOpenAttemptEvent
import dev.roxandi.manna.api.event.MannaDropPhaseEvent
import dev.roxandi.manna.api.event.MannaDropScheduleEvent
import dev.roxandi.manna.api.event.MannaDropSpawnEvent
import dev.roxandi.manna.api.event.MannaLootRevealEvent
import dev.roxandi.manna.api.event.MannaLootRollEvent
import dev.roxandi.manna.api.event.MannaLootTakeEvent
import dev.roxandi.manna.api.event.MannaLootTakenEvent
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.carrier.RecordingCarrierWorld
import dev.roxandi.manna.core.sqlite
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.schedule.SpawnRequest
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import org.mockbukkit.mockbukkit.plugin.PluginMock
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class MannaCorePaperEventsTest {
    @TempDir
    lateinit var dir: Path

    private lateinit var server: ServerMock
    private lateinit var addon: PluginMock
    private lateinit var plugin: PluginMock
    private lateinit var core: MannaCore
    private val point = DropPoint("world", 0.0, 64.0, 0.0)
    private val clock = VirtualClock()

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        server.addSimpleWorld("world")
        addon = MockBukkit.createMockPlugin("EventsAddon")
        plugin = MockBukkit.createMockPlugin("Manna")
        core = newCore()
        core.start(emptyList(), emptyMap())
    }

    private fun newCore(): MannaCore =
        MannaCore(
            plugin = plugin,
            snapshot = checkNotNull(EXAMPLES_COMPILED.snapshot),
            handlers = EXAMPLES_COMPILED.handlers,
            database = sqlite(dir),
            clock = clock,
            restartAt = { null },
            points = PointSource { _, _ -> CompletableFuture.completedFuture(point) },
            carrierWorld = RecordingCarrierWorld(server),
            load = LoadMeter({ 20.0 }, { 5.0 }),
        )

    @AfterEach
    fun tearDown() {
        core.stop()
        MockBukkit.unmock()
    }

    @Test
    @Tag("R-DROP-01")
    fun `a schedule veto skips creation and a creation veto does not charge`() {
        val schedules = mutableListOf<String>()
        val created = mutableListOf<MannaDropCreatedEvent>()
        listen<MannaDropScheduleEvent> {
            schedules += it.caller
            it.setCancelled(true)
        }
        listen<MannaDropCreateEvent> { it.setCancelled(true) }
        listen<MannaDropCreatedEvent> { created += it }

        core.start(request("common", "schedule:fixtures"), at = point, force = true)
        schedules shouldBe listOf("schedule:fixtures")
        core.manager.drops.shouldBeEmpty()

        val type = checkNotNull(EXAMPLES_COMPILED.snapshot).drops.getValue("common")
        var charges = 0
        core.manager.create(type, point, "flare:Steve") {
            charges++
            true
        }
        charges shouldBe 0
        schedules shouldBe listOf("schedule:fixtures")
        created.shouldBeEmpty()
        core.manager.drops.shouldBeEmpty()
    }

    @Test
    @Tag("R-CAR-03")
    @Tag("R-DROP-10")
    fun `a carrier veto after announcement ends the drop without rolling or spawning`() {
        val ended = mutableListOf<EndReason>()
        val rolls = mutableListOf<Int>()
        listen<MannaDropSpawnEvent> { it.setCancelled(true) }
        listen<MannaLootRollEvent> { rolls += it.entryCount }
        listen<MannaDropEndEvent> { ended += it.reason }

        core.start(request("storm"), at = point, force = true)
        val drop = core.manager.drops.single()
        drop.state.phase shouldBe DropPhase.ANNOUNCED
        clock.advance(30.seconds)
        core.manager.wake(drop.id)

        core.manager.drops.shouldBeEmpty()
        rolls.shouldBeEmpty()
        ended shouldBe listOf(EndReason.CANCELLED)
        server.entities.shouldBeEmpty()
    }

    @Test
    @Tag("R-DROP-01")
    @Tag("R-OPEN-01")
    @Tag("R-PROT-02")
    fun `listeners can veto opening and taking without suppressing a later confirmed take`() {
        val player = server.addPlayer("Steve")
        val phases = mutableListOf<Phase>()
        val rolls = mutableListOf<Int>()
        val reveals = mutableListOf<Int>()
        val taken = mutableListOf<MannaLootTakenEvent>()
        var cancelOpen = true
        var cancelTake = true
        listen<MannaDropPhaseEvent> { phases += it.phase }
        listen<MannaLootRollEvent> { rolls += it.entryCount }
        listen<MannaLootRevealEvent> { reveals += it.slot }
        listen<MannaLootTakenEvent> { taken += it }
        listen<MannaDropOpenAttemptEvent> { it.setCancelled(cancelOpen) }
        listen<MannaLootTakeEvent> { it.setCancelled(cancelTake) }

        core.start(request("common"), at = point, force = true, now = true)
        val drop = core.manager.drops.single()
        clock.advance(1.minutes)
        core.manager.wake(drop.id)
        drop.state.phase shouldBe DropPhase.LANDED

        core.openings.click(drop.id, player)
        drop.state.phase shouldBe DropPhase.LANDED
        reveals.shouldBeEmpty()
        cancelOpen = false
        core.openings.click(drop.id, player)
        clock.advance(30.seconds)
        core.manager.wake(drop.id)
        drop.state.phase shouldBe DropPhase.OPEN
        phases shouldBe listOf(Phase.SCHEDULED, Phase.FALLING, Phase.LANDED, Phase.REVEALING, Phase.OPEN)
        rolls.single() shouldBe reveals.size
        val slot =
            drop.state.revealedSlots.keys
                .first()
        clock.advance(1.seconds)

        click(player, slot)
        taken.shouldBeEmpty()
        drop.state.revealedSlots.containsKey(slot) shouldBe true
        cancelTake = false
        click(player, slot)

        val event = taken.single()
        event.drop.id shouldBe drop.id.value
        event.playerId shouldBe player.uniqueId
        event.playerName shouldBe player.name
        event.loot.slot shouldBe slot
        drop.state.revealedSlots.containsKey(slot) shouldBe false
    }

    @Test
    @Tag("R-PERS-02")
    fun `restoring a landed drop does not replay creation or spawn and roll events`() {
        val events = mutableListOf<String>()
        listen<MannaDropCreatedEvent> { events += "create" }
        listen<MannaDropSpawnEvent> { events += "spawn" }
        listen<MannaLootRollEvent> { events += "roll" }

        core.start(request("storm"), at = point, force = true, now = true)
        val id =
            core.manager.drops
                .single()
                .id
        events shouldBe listOf("create", "spawn", "roll")
        core.stop()

        events.clear()
        core = newCore()
        val saved = core.store.read { it.loadActive() }.get()
        core.start(saved, emptyMap())

        core.manager
            .find(id)
            ?.state
            ?.phase shouldBe DropPhase.LANDED
        events.shouldBeEmpty()
    }

    private fun click(
        player: PlayerMock,
        slot: Int,
    ) {
        val click =
            InventoryClickEvent(
                player.openInventory,
                InventoryType.SlotType.CONTAINER,
                slot,
                ClickType.LEFT,
                InventoryAction.PICKUP_ALL,
            )
        server.pluginManager.callEvent(click)
    }

    private fun request(
        type: String,
        caller: String = "command:fixtures",
    ) = SpawnRequest(type, caller, clock.nowMillis)

    private inline fun <reified T : Event> listen(crossinline handler: (T) -> Unit) {
        server.pluginManager.registerEvent(
            T::class.java,
            object : Listener {},
            EventPriority.NORMAL,
            { _, event -> handler(event as T) },
            addon,
        )
    }
}
