package dev.roxandi.manna.testkit

import dev.roxandi.manna.engine.content.MannaContentCompiler
import dev.roxandi.manna.engine.content.MannaEnvironment
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.EndReason
import dev.roxandi.manna.engine.machine.MachineContext
import dev.roxandi.manna.engine.machine.MachineRules
import dev.roxandi.manna.engine.machine.RevealStep
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

class SimDropsTest {
    @Suppress("LongMethod")
    @Test
    @Tag("R-DROP-01")
    @Tag("R-DROP-11")
    @Tag("R-OPEN-02")
    fun `SimDrops runs the S-04 cycle and journals it`() {
        val content =
            MannaContentCompiler(
                MannaEnvironment(
                    variables = mapOf("MANNA_WEBHOOK_EVENTS" to "https://example.com/events"),
                    knownWorlds = setOf("world"),
                    worldMaxHeight = 320,
                ),
            ).compile(Path("../docs/examples"))
        content.hasErrors() shouldBe false
        val snapshot = checkNotNull(content.snapshot)
        val legendary = snapshot.drops.getValue("legendary")
        val handlers = content.handlers.getValue("legendary")
        MachineRules.of(legendary).fall shouldBe 20_000
        val steps =
            listOf(
                RevealStep(0, 0, 0, "diamond", 4, "rare"),
                RevealStep(4_000, 1, 1, "gold", 8, "common"),
                RevealStep(8_000, 2, 2, "apple", 2, "common"),
                RevealStep(12_000, 3, 3, "scrap", 1, "epic"),
                RevealStep(30_000, 4, 4, "elytra", 1, "legendary"),
                RevealStep(31_000, 5, 5, "chestplate", 1, "epic"),
            )
        val sim =
            SimDrops(
                VirtualClock(),
                MachineContext.of(legendary, handlers, lootTotal = 6, revealSteps = steps),
                handlers,
            )

        sim.step(DropInput.Wake(0))
        sim.step(DropInput.Wake(90_000))
        sim.step(DropInput.Wake(120_000))
        sim.step(DropInput.Wake(140_000))
        sim.step(DropInput.Wake(230_000))
        sim.step(DropInput.ContainerOpened("Steve", 230_001))
        sim.step(DropInput.HoldProgress("Steve", 240, 242_001))
        sim.step(DropInput.Wake(273_001))
        (0..5).forEach { slot -> sim.step(DropInput.TakeAttempt("Steve", slot, "left", 273_002L + slot)) }

        sim.state.isEnded shouldBe true
        sim.state.endReason shouldBe EndReason.LOOTED
        sim.executed.map { it.mechanic } shouldContain "command"
        val command = sim.executed.first { it.mechanic == "command" }
        command.args["cmd"] shouldBe "say Legendary cargo has landed: 300"
        sim.fired.map { it.event } shouldContainExactly
            listOf(
                "schedule",
                "announce",
                "countdown",
                "fall_start",
                "land",
                "unlock",
                "open_start",
                "open_progress",
                "open_progress",
                "open_progress",
                "opened",
                "reveal",
                "reveal",
                "reveal",
                "reveal",
                "reveal_rare",
                "reveal",
                "reveal_rare",
                "reveal",
                "reveal_rare",
                "take",
                "take",
                "take",
                "take",
                "take",
                "take",
                "looted",
                "end",
            )

        val report = Path("build/reports/manna/s04-journal.txt")
        report.parent.createDirectories()
        report.writeText(sim.journalText())
        println("S-04 journal: ${report.toAbsolutePath()}")
    }
}
