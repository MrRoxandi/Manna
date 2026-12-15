// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.event

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.DropTypeId
import dev.roxandi.manna.api.EndReason
import dev.roxandi.manna.api.Phase
import dev.roxandi.manna.api.Rarity
import io.kotest.matchers.shouldBe
import org.bukkit.Location
import org.bukkit.event.Cancellable
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.mockbukkit.mockbukkit.MockBukkit

class DropEventTest {
    private val drop = DropId("k3")
    private val type = DropTypeId("drops/common")

    @Test
    fun `the schedule event is cancellable and keeps its values`() {
        val event = MannaDropScheduleEvent(drop, type, "schedule:evening")

        event.dropId shouldBe drop
        event.typeId shouldBe type
        event.caller shouldBe "schedule:evening"
        event.isCancelled() shouldBe false
        event.setCancelled(true)
        event.isCancelled() shouldBe true
        event.getHandlers() shouldBe MannaDropScheduleEvent.getHandlerList()
    }

    @Test
    fun `the spawn event is cancellable and keeps its values`() {
        val location = Location(null, 10.0, 70.0, -20.0)
        val event = MannaDropSpawnEvent(drop, type, location)

        event.dropId shouldBe drop
        event.typeId shouldBe type
        event.location shouldBe location
        event.isCancelled() shouldBe false
        event.setCancelled(true)
        event.isCancelled() shouldBe true
        event.getHandlers() shouldBe MannaDropSpawnEvent.getHandlerList()
    }

    @Test
    fun `the phase event reports the new phase and cannot be cancelled`() {
        val event = MannaDropPhaseEvent(drop, Phase.OPENING)

        event.dropId shouldBe drop
        event.phase shouldBe Phase.OPENING
        Cancellable::class.java.isInstance(event) shouldBe false
        event.getHandlers() shouldBe MannaDropPhaseEvent.getHandlerList()
    }

    @Test
    fun `the loot roll event reports the rolled entry count`() {
        val event = MannaLootRollEvent(drop, type, 7)

        event.dropId shouldBe drop
        event.typeId shouldBe type
        event.entryCount shouldBe 7
        Cancellable::class.java.isInstance(event) shouldBe false
        event.getHandlers() shouldBe MannaLootRollEvent.getHandlerList()
    }

    @Test
    fun `the reveal event reports the slot and the item`() {
        val event = MannaLootRevealEvent(drop, 12, "Diamond", 3, Rarity.RARE)

        event.dropId shouldBe drop
        event.slot shouldBe 12
        event.itemName shouldBe "Diamond"
        event.amount shouldBe 3
        event.rarity shouldBe Rarity.RARE
        Cancellable::class.java.isInstance(event) shouldBe false
        event.getHandlers() shouldBe MannaLootRevealEvent.getHandlerList()
    }

    @Test
    fun `the take event is cancellable and keeps the taker and the item`() {
        val server = MockBukkit.mock()
        try {
            val player = server.addPlayer("taker")
            val event = MannaLootTakeEvent(drop, player, 12, "Diamond", 1, Rarity.LEGENDARY)

            event.dropId shouldBe drop
            event.player shouldBe player
            event.slot shouldBe 12
            event.itemName shouldBe "Diamond"
            event.amount shouldBe 1
            event.rarity shouldBe Rarity.LEGENDARY
            event.isCancelled() shouldBe false
            event.setCancelled(true)
            event.isCancelled() shouldBe true
            event.getHandlers() shouldBe MannaLootTakeEvent.getHandlerList()
        } finally {
            MockBukkit.unmock()
        }
    }

    @Test
    fun `the end event reports the reason and cannot be cancelled`() {
        val event = MannaDropEndEvent(drop, type, EndReason.despawn("idle"))

        event.dropId shouldBe drop
        event.typeId shouldBe type
        event.reason shouldBe EndReason.despawn("idle")
        Cancellable::class.java.isInstance(event) shouldBe false
        event.getHandlers() shouldBe MannaDropEndEvent.getHandlerList()
    }

    @Test
    fun `every event can be registered with a handler list`() {
        assertDoesNotThrow {
            MannaDropScheduleEvent.getHandlerList()
            MannaDropSpawnEvent.getHandlerList()
            MannaDropPhaseEvent.getHandlerList()
            MannaLootRollEvent.getHandlerList()
            MannaLootRevealEvent.getHandlerList()
            MannaLootTakeEvent.getHandlerList()
            MannaDropEndEvent.getHandlerList()
        }
    }
}
