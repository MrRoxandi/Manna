// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.storage

import dev.roxandi.manna.core.container.LootItem
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.EndReason
import dev.roxandi.manna.engine.machine.RevealStep
import dev.roxandi.manna.engine.machine.RevealedItem
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.orNull
import io.kotest.property.arbitrary.set
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-PERS-01")
class DropCodecTest {
    private val text = Arb.string(0, 12)
    private val moment = Arb.long(0, 4_000_000_000_000)

    private val revealed =
        arbitrary {
            val slot = Arb.int(0, 53).bind()
            RevealedItem(
                step =
                    RevealStep(
                        at = moment.bind(),
                        slot = slot,
                        itemIndex = Arb.int(0, 100).bind(),
                        itemName = text.bind(),
                        amount = Arb.int(1, 64).bind(),
                        rarity = text.bind(),
                    ),
                revealedAt = moment.bind(),
                taken = Arb.boolean().bind(),
            )
        }

    private val states =
        arbitrary {
            DropState(
                id = "drop-" + Arb.int(0, 1_000).bind(),
                phase = Arb.enum<DropPhase>().bind(),
                since = moment.bind(),
                createdAt = moment.bind(),
                deadline = moment.orNull().bind(),
                unlocked = Arb.boolean().bind(),
                countdownsFired = Arb.set(Arb.long(0, 600_000), 0..4).bind(),
                failedConditions = Arb.set(text, 0..3).bind(),
                revealed = Arb.int(0, 54).bind(),
                revealedSlots =
                    Arb
                        .list(revealed, 0..6)
                        .bind()
                        .distinctBy { it.step.itemIndex }
                        .associateBy { it.step.slot },
                revealDue = Arb.list(moment, 0..6).bind(),
                nextStep = Arb.int(0, 54).bind(),
                taken = Arb.int(0, 54).bind(),
                takenBy = Arb.map(text, Arb.int(0, 54), maxSize = 4).bind(),
                opener = text.orNull().bind(),
                endReason = text.orNull().bind()?.let(::EndReason),
            )
        }

    @Test
    fun `a state written and read back is the same, but for what a restart drops`() {
        runBlocking {
            checkAll(200, states, moment) { state, savedAt ->
                val drop = StoredDrop(state, "common", 7, DropPoint("world", 1.0, 2.0, 3.0), 9, "test", savedAt)

                val (read, readSavedAt) =
                    DropCodec.state(
                        state.id,
                        state.phase.key,
                        state.since,
                        state.createdAt,
                        state.endReason?.key,
                        DropCodec.deadlines(drop),
                        DropCodec.lootRows(drop),
                    )

                read shouldBe state.copy(holds = emptyMap())
                readSavedAt shouldBe savedAt
            }
        }
    }

    @Test
    fun `quotes, backslashes and control characters survive the JSON`() {
        val name = """a"b\c""" + "\n" + "d\u0001é"
        val state = DropState(id = "d", opener = name, takenBy = mapOf(name to 2))
        val drop = StoredDrop(state, "t", 0, DropPoint("w", 0.0, 0.0, 0.0), 0, "c", 5)

        val (read, _) = DropCodec.state("d", "scheduled", 0, 0, null, DropCodec.deadlines(drop), emptyList())

        read.opener shouldBe name
        read.takenBy shouldBe mapOf(name to 2)
    }

    @Test
    fun `numbers and other values are written as JSON`() {
        Json.write(listOf(1.5, 'x', null)) shouldBe "[1.5,\"x\",null]"
    }

    @Test
    fun `old JSON without the time of the write takes the start of the phase`() {
        DropCodec.state("d", "open", 42, 0, null, "{}", emptyList()).second shouldBe 42
    }

    @Test
    fun `loot rows compare by content`() {
        val row = LootRow(1, byteArrayOf(1, 2), "rare", 5, 3)

        row shouldBe row.copy(item = byteArrayOf(1, 2))
        (row == row.copy(slot = 4)) shouldBe false
        (row == row.copy(takenBy = "Steve")) shouldBe false
        (row.equals("row")) shouldBe false
        row.hashCode() shouldBe row.copy(item = byteArrayOf(1, 2)).hashCode()
    }

    @Test
    @Tag("R-LOOT-01")
    @Tag("R-PERS-02")
    fun `rolled loot comes back whole, and a taken item never returns to its slot`() {
        val items =
            listOf(
                LootItem(
                    0,
                    "minecraft:diamond",
                    3,
                    "rare",
                    name = "<aqua>Gem",
                    lore = listOf("a"),
                    enchant =
                        mapOf("unbreaking" to 2),
                ),
                LootItem(1, "minecraft:bread", 8, "common"),
                LootItem(2, null, 1, "rare", reward = listOf("command{cmd=x}"), icon = "minecraft:gold_ingot"),
            )
        val shown = { index: Int, slot: Int -> RevealedItem(RevealStep(1_000, slot, index, "x", 1, "rare"), 500) }
        val state = DropState("d", phase = DropPhase.OPEN, revealedSlots = mapOf(4 to shown(0, 4)))
        val drop =
            StoredDrop(
                state = state,
                typeId = "t",
                typeHash = 0,
                point = DropPoint("w", 0.0, 0.0, 0.0),
                seed = 0,
                caller = "c",
                savedAt = 0,
                loot = items,
                takenBy = mapOf(1 to Taken("Steve", 900)),
            )

        val rows = DropCodec.lootRows(drop)
        rows.map { it.index } shouldBe listOf(0, 1, 2)
        rows[1].takenBy shouldBe "Steve"
        rows[2].revealedAt shouldBe null

        val (loot, taken) = DropCodec.loot(rows)
        loot shouldBe items
        taken shouldBe mapOf(1 to Taken("Steve", 900))
        // A row taken while it was in a slot stays out of the slots.
        val stale = rows[1].copy(revealedAt = 700, slot = 5)
        val (read, _) = DropCodec.state("d", "open", 0, 0, null, "{}", listOf(rows[0], stale, rows[2]))
        read.revealedSlots.keys shouldBe setOf(4)
    }

    @Test
    fun `a drop that has not landed has no loot`() {
        DropCodec.loot(emptyList()) shouldBe (null to emptyMap())
    }
}
