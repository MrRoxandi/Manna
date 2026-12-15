// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.command

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.exceptions.CommandSyntaxException
import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.provider.RegionService
import dev.roxandi.manna.api.provider.SeasonProvider
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.action.DropActions
import dev.roxandi.manna.core.bootstrap.MannaServices
import dev.roxandi.manna.core.runtime.ConditionContext
import dev.roxandi.manna.core.runtime.LoadMeter
import dev.roxandi.manna.core.runtime.MannaCore
import dev.roxandi.manna.core.runtime.PointSource
import dev.roxandi.manna.core.runtime.SpawnFacts
import dev.roxandi.manna.core.sqlite
import dev.roxandi.manna.core.storage.AuditRow
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.content.MannaDiagnosticCode
import dev.roxandi.manna.engine.domain.MannaSnapshot
import dev.roxandi.manna.engine.schedule.WorldFacts
import dev.roxandi.quill.core.Diagnostic
import dev.roxandi.quill.core.Severity
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import io.mockk.mockk
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.block.Container
import org.bukkit.command.CommandSender
import org.bukkit.entity.Entity
import org.bukkit.inventory.ItemStack
import org.bukkit.permissions.Permission
import org.bukkit.permissions.PermissionDefault
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import org.mockbukkit.mockbukkit.plugin.PluginMock
import org.mockbukkit.mockbukkit.world.WorldMock
import java.nio.file.Path
import java.time.Instant
import java.util.concurrent.CompletableFuture

@Tag("R-CMD-01")
class MannaCommandsTest {
    @TempDir
    lateinit var dir: Path

    private lateinit var server: ServerMock
    private lateinit var plugin: PluginMock
    private lateinit var world: WorldMock
    private lateinit var admin: PlayerMock
    private lateinit var player: PlayerMock
    private val clock = VirtualClock()
    private val point = DropPoint("world", 0.0, 64.0, 0.0)
    private val dispatcher = CommandDispatcher<CommandSourceStack>()
    private var running: MannaCore? = null
    private var restart: Instant? = null
    private var reloadDiagnostics = emptyList<Diagnostic>()
    private var reloads = 0

    private val free =
        EXAMPLES_COMPILED.snapshot!!.let { base ->
            base.copy(
                packs = mapOf("winter" to "1.0"),
                drops = base.drops.mapValues { (_, type) -> type.copy(conditions = emptyList()) },
                schedules = base.schedules.mapValues { (_, schedule) -> schedule.copy(enabled = true) },
            )
        }

    private val host =
        object : CommandHost {
            override val core get() = running

            override fun validate() = reloadDiagnostics

            override fun reload(): List<Diagnostic> {
                if (reloadDiagnostics.none { it.severity == Severity.ERROR }) reloads++
                return reloadDiagnostics
            }

            override fun announceRestart(at: Instant?) {
                restart = at
            }
        }

    private class Source(
        private val sender: CommandSender,
        private val at: Location,
    ) : CommandSourceStack {
        override fun getLocation() = at

        override fun getSender() = sender

        override fun getExecutor(): Entity? = sender as? Entity

        override fun withLocation(location: Location): CommandSourceStack = Source(sender, location)

        override fun withExecutor(executor: Entity): CommandSourceStack = this
    }

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        plugin = MockBukkit.createMockPlugin("Manna")
        world = server.addSimpleWorld("world")
        admin = server.addPlayer("Admin").also { it.isOp = true }
        player = server.addPlayer("Steve").also { it.isOp = false }
        // R-CMD-02: as paper-plugin.yml declares it, every player may use the player commands.
        server.pluginManager.addPermission(Permission(MannaCommands.PLAYER, PermissionDefault.TRUE))
        admin.teleport(Location(world, 10.0, 70.0, 10.0))
        dispatcher.root.addChild(MannaCommands(host).tree())
    }

    @AfterEach
    fun tearDown() {
        running?.stop()
        MockBukkit.unmock()
    }

    private fun core(snapshot: MannaSnapshot = free): MannaCore =
        MannaCore(
            plugin = plugin,
            snapshot = snapshot,
            handlers = EXAMPLES_COMPILED.handlers,
            database = sqlite(dir),
            clock = clock,
            restartAt = { restart },
            points = PointSource { _, _ -> CompletableFuture.completedFuture(point) },
            load = LoadMeter({ 20.0 }, { 5.0 }),
        ).also {
            it.start(emptyList(), emptyMap())
            running = it
        }

    private fun said(sender: PlayerMock): List<String> =
        generateSequence { sender.nextComponentMessage() }
            .map { PlainTextComponentSerializer.plainText().serialize(it) }
            .toList()

    private fun run(
        command: String,
        sender: PlayerMock = admin,
    ): List<String> {
        dispatcher.execute(command, Source(sender, sender.location))
        return said(sender)
    }

    private fun suggestions(
        command: String,
        sender: PlayerMock = admin,
    ): List<String> {
        val parse = dispatcher.parse(command, Source(sender, sender.location))
        return dispatcher
            .getCompletionSuggestions(parse)
            .get()
            .list
            .map { it.text }
    }

    @Test
    @Tag("R-CMD-02")
    fun `a player without the permission sees no admin command, and every player has next and notify`() {
        core()
        assertThrows<CommandSyntaxException> { run("manna list", player) }
        assertThrows<CommandSyntaxException> { run("manna packs", player) }
        run("manna packs") shouldBe listOf("winter 1.0")
        assertThrows<CommandSyntaxException> { run("manna start common", player) }
        // The client sees only the branches it may use; the dispatcher itself suggests every literal.
        val source = Source(player, player.location)
        dispatcher.root
            .getChild("manna")
            .children
            .filter { it.canUse(source) }
            .map { it.name } shouldBe
            listOf("next", "notify")

        run("manna notify off", player) shouldBe listOf("notifications off")
        DropActions.isMuted(player) shouldBe true
        run("manna notify on", player) shouldBe listOf("notifications on")
        DropActions.isMuted(player) shouldBe false
    }

    @Test
    fun `a suggested pack id can be used to start a drop`() {
        val frost = free.drops.getValue("common").copy(id = "winter:frost")
        core(free.copy(drops = mapOf(frost.id to frost)))
        val argument = suggestions("manna start win").single()
        argument shouldBe "\"winter:frost\""
        run("manna start $argument here").joinToString() shouldContain "created"
    }

    @Test
    fun `the arguments suggest the types, the drops, the schedules and the tables`() {
        val core = core()
        suggestions("manna start ").shouldContainAll(free.drops.keys.toList())
        suggestions("manna start leg") shouldBe listOf("legendary")
        suggestions("manna schedule pause ").shouldContainAll(
            core.schedules.states.keys
                .toList(),
        )
        suggestions("manna loot roll ").shouldContainAll(free.loot.keys.toList())

        run("manna start common here")
        val id =
            core.manager.drops
                .single()
                .id.value
        suggestions("manna stop ") shouldBe listOf("all", id).sorted()
        suggestions("manna info ") shouldBe listOf(id)
    }

    @Test
    @Tag("R-CMD-03")
    fun `start creates a drop here, at a point or near a player, and stop ends it`() {
        val core = core()
        run("manna start common here").joinToString(" | ") shouldContain "created"
        core.manager.drops
            .single()
            .point shouldBe DropPoint("world", 10.0, 70.0, 10.0)

        run("manna start common at 1 2 3 --now")
        core.manager.drops.map { it.point } shouldContain DropPoint("world", 1.0, 2.0, 3.0)

        player.teleport(Location(world, 50.0, 64.0, 50.0))
        run("manna start common near Steve --force")
        core.manager.drops.map { it.point } shouldContain DropPoint("world", 50.0, 64.0, 50.0)
        run("manna start common near Nobody") shouldBe listOf("no player Nobody")
        run("manna start nothing").joinToString(" | ") shouldContain "does not exist"
        run("manna start common").joinToString(" | ") shouldContain "created"

        run("manna list").size shouldBe 4
        val id =
            core.manager.drops
                .first()
                .id.value
        run("manna info $id").first() shouldStartWith id
        run("manna info nothing") shouldBe listOf("no drop nothing")
        run("manna tp $id")
        run("manna stop $id --keep-loot") shouldBe listOf("stopped 1")
        run("manna stop all") shouldBe listOf("stopped 3")
        run("manna stop nothing") shouldBe listOf("no drop nothing")
        run("manna list") shouldBe listOf("no active drops")
    }

    @Test
    @Tag("R-FLR-01")
    fun `flare give hands flares to a player and tells what is wrong`() {
        val core = core()
        run("manna flare give Steve signal_flare 3") shouldBe listOf("gave 3 of signal_flare to Steve")
        run("manna flare give Steve signal_flare") shouldBe listOf("gave 1 of signal_flare to Steve")
        run("manna flare give Steve nothing") shouldBe listOf("no flare nothing")
        run("manna flare give Nobody signal_flare") shouldBe listOf("Nobody is not online")
        player.inventory.contents
            .filterNotNull()
            .sumOf { it.amount } shouldBe 4
        suggestions("manna flare give Steve ") shouldBe listOf("signal_flare")
        suggestions("manna flare give ") shouldContain "Steve"
        core.flares.stack(core.snapshot.flares.getValue("signal_flare"), 1).amount shouldBe 1
    }

    @Test
    @Tag("R-CMD-03")
    fun `start --force skips the conditions of the type but never max_active`() {
        val strict = EXAMPLES_COMPILED.snapshot!!.let { it.copy(config = it.config.copy(maxActive = 1)) }
        val core = core(strict)
        run("manna start storm here").joinToString(" | ") shouldContain "no drop"
        run("manna start storm here --force").joinToString(" | ") shouldContain "created"
        run("manna start storm here --force").joinToString(" | ") shouldContain "no drop"
        core.manager.size shouldBe 1
    }

    @Test
    @Tag("R-SCH-08")
    fun `schedules pause, resume, skip and tell the next moment`() {
        val core = core()
        val id =
            core.schedules.states.keys
                .first()
        run("manna schedule pause $id") shouldBe listOf("$id: pause")
        core.schedules.states
            .getValue(id)
            .paused shouldBe true
        run("manna schedule list").first { it.startsWith(id) } shouldContain "paused"
        run("manna schedule next $id").first() shouldContain "paused"
        run("manna schedule resume $id") shouldBe listOf("$id: resume")
        run("manna schedule skip $id") shouldBe listOf("$id: skip")
        run("manna schedule next $id").last() shouldContain "active drops 0"
        run("manna schedule next nothing") shouldBe listOf("no schedule nothing")
        run("manna schedule pause nothing") shouldBe listOf("no schedule nothing")
        run("manna next", player).first() shouldContain " at "
    }

    @Test
    @Tag("R-LOC-04")
    fun `points are added at the sender, listed, shown and removed`() {
        val core = core()
        run("manna points list") shouldBe listOf("no pools")
        run("manna points add arena a1") shouldBe listOf("arena/a1 added")
        run("manna points add arena a2")
        core.poolPoints.size shouldBe 2
        run("manna points list") shouldBe listOf("arena: 2")
        run("manna points show arena").first() shouldBe "a1 world 10 70 10"
        run("manna points show nothing") shouldBe listOf("no points")
        run("manna points remove arena a1") shouldBe listOf("arena/a1 removed")
        run("manna points remove arena a1") shouldBe listOf("no point arena/a1")
        core.store.flush().get()
        core.store
            .read { it.loadPoints() }
            .get()
            .map { it.id } shouldBe listOf("a2")
    }

    @Test
    fun `loot roll sums a table and tells a missing one`() {
        core()
        val table = free.loot.keys.first()
        run("manna loot roll $table 5").first() shouldBe "5 rolls of $table"
        val report = run("manna loot roll $table")
        report.first() shouldBe "1000 rolls of $table"
        report[1] shouldStartWith "average "
        report.any { it.startsWith("rarity common: ") } shouldBe true
        run("manna loot roll nothing") shouldBe listOf("no table nothing")
    }

    @Test
    @Tag("R-COND-02")
    fun `season and temperature conditions ask the bridge and fail without it`() {
        val services = MannaServices()
        services.registerSeasonProvider(
            object : SeasonProvider {
                override fun season(location: Location) = "winter"

                override fun temperature(location: Location) = -5.0
            },
        )
        val facts =
            SpawnFacts(
                DropPoint("world", 0.0, 64.0, 0.0),
                "minecraft:plains",
                "overworld",
                0.0,
                "test",
                season = { services.seasons?.season(Location(null, 0.0, 0.0, 0.0)) },
                temperature = { services.seasons?.temperature(Location(null, 0.0, 0.0, 0.0)) },
            )
        val context = ConditionContext(mockk<WorldFacts>(), facts)

        context.value("season", emptyList()) shouldBe "winter"
        context.value("temperature", emptyList()) shouldBe -5.0
        val bare = ConditionContext(mockk<WorldFacts>(), facts.copy(season = { null }))
        bare.value("season", emptyList()) shouldBe null
    }

    @Test
    @Tag("R-DESP-05")
    fun `a region bridge that registers after the start still cleans up once the bridges are ready`() {
        val core = core()
        val kept = mutableListOf<Set<DropId>>()
        core.protections.register(
            object : RegionService {
                override fun create(
                    dropId: DropId,
                    location: Location,
                    radius: Int,
                ) = false

                override fun remove(dropId: DropId) = Unit

                override fun retain(active: Set<DropId>) {
                    kept += active
                }
            },
        )

        core.bridgesReady()

        kept shouldBe listOf(emptySet<DropId>())
    }

    @Test
    @Tag("R-CMD-05")
    fun `from-chest writes the chest in view as a new table and then adds a pool to it`() {
        val core = core()
        val block = world.getBlockAt(3, 64, 3)
        block.type = Material.CHEST
        (block.state as Container).inventory.addItem(ItemStack(Material.BREAD, 4))
        // MockBukkit traces no sight line, so this player looks at the chest by decree.
        val looker =
            object : PlayerMock(server, "Looker") {
                override fun getTargetBlockExact(maxDistance: Int) = block
            }
        server.addPlayer(looker)
        looker.isOp = true

        run("manna loot from-chest mine", looker).single() shouldStartWith "wrote 1 items to loot/mine.yml"
        run("manna loot from-chest mine extra", looker).single() shouldStartWith "wrote 1 items"
        val file = core.plugin.dataFolder.resolve("loot/mine.yml")
        file.readText() shouldContain "# extra"
        file.writeText("rolls: 1\n")
        run("manna loot from-chest mine", looker) shouldBe listOf("mine.yml has no block list under pools:")
        file.delete()
    }

    @Test
    @Tag("R-CMD-05")
    fun `from-chest tells what it needs and refuses a bad table id`() {
        core()
        run("manna loot from-chest Bad_Table") shouldBe listOf("not a table id: Bad_Table")
        run("manna loot from-chest mine") shouldBe listOf("look at a chest or a barrel with items in it")
    }

    @Test
    @Tag("R-CMD-04")
    fun `validate and reload report the diagnostics, and a reload with errors changes nothing`() {
        core()
        run("manna validate") shouldBe listOf("valid")
        run("manna reload") shouldBe listOf("reloaded")
        reloads shouldBe 1
        reloadDiagnostics =
            listOf(Diagnostic(MannaDiagnosticCode.STORAGE_MIGRATION, "broken", SourcePos("x.yml", 1, 1)))
        run("manna reload").joinToString(" | ") shouldContain "broken"
        reloads shouldBe 1
    }

    @Test
    @Tag("R-COND-04")
    fun `restart-at takes a clock time or a duration, and cancel clears it`() {
        core()
        run("manna restart-at 30m").joinToString(" | ") shouldContain "restart announced"
        restart shouldBe Instant.ofEpochMilli(clock.nowMillis).plusSeconds(1800)
        run("manna restart-at 1h 30m")
        restart shouldBe Instant.ofEpochMilli(clock.nowMillis).plusSeconds(5400)
        run("manna restart-at 23:59").joinToString(" | ") shouldContain "restart announced"
        run("manna restart-at 0:00").joinToString(" | ") shouldContain "restart announced"
        run("manna restart-at 25:00") shouldBe listOf("not a time: 25:00")
        run("manna restart-at soon") shouldBe listOf("not a time: soon")
        run("manna restart-at cancel") shouldBe listOf("no restart announced")
        restart shouldBe null
    }

    @Test
    @Tag("R-DROP-11")
    fun `log shows the audit, debug traces the steps and perf reports the tick`() {
        val core = core()
        run("manna start common here")
        val drop = core.manager.drops.single()
        val id = drop.id.value
        run("manna debug $id") shouldBe listOf("tracing $id")
        core.manager.stop(drop.id, "test")
        said(admin).first() shouldStartWith id
        run("manna debug $id") shouldBe listOf("not tracing $id")
        run("manna debug perf").first() shouldContain "ticks"

        core.store.flush().get()
        dispatcher.execute("manna log $id", Source(admin, admin.location))
        core.store.read { }.get()
        said(admin).isNotEmpty() shouldBe true
    }

    @Test
    @Tag("R-AUD-04")
    @Tag("R-AUD-01")
    fun `log player shows the takes and flags of a player within the days and the purge drops the old ones`() {
        val core = core()
        val now = core.clock.nowMillis
        val day = 86_400_000L
        core.store.audit(
            listOf(
                AuditRow("d1", "Alex", "take", "minecraft:bread x3", now - 1_000),
                AuditRow("d1", "Alex", "anomaly", "3 fast takes", now - 500, "fast_reaction"),
                AuditRow("d0", "alex", "take", "minecraft:stone x1", now - 10 * day),
                AuditRow("d1", "Steve", "take", "minecraft:gold_ingot x1", now - 900),
            ),
        )
        core.store.flush().get()

        dispatcher.execute("manna log player Alex", Source(admin, admin.location))
        core.store.read { }.get()
        val week = said(admin)
        week.size shouldBe 2
        week.last() shouldContain "[fast_reaction]"

        dispatcher.execute("manna log player ALEX 30", Source(admin, admin.location))
        core.store.read { }.get()
        said(admin).size shouldBe 3

        dispatcher.execute("manna log player Nobody", Source(admin, admin.location))
        core.store.read { }.get()
        said(admin) shouldBe listOf("no log for Nobody in 7 days")

        core.store.read { it.purgeAudit(now - 5 * day) }.get() shouldBe 1
        core.store
            .read { it.auditOfPlayer("alex", Long.MIN_VALUE) }
            .get()
            .size shouldBe 2
    }

    @Test
    @Tag("R-BRG-03")
    fun `the placeholders answer the schedule, the active drops and the player`() {
        val core = core()
        val values = core.placeholders
        values.resolve("active_count", null) shouldBe "0"
        values.resolve("active_1_name", null) shouldBe ""
        values.resolve("nearest_distance", admin) shouldBe null
        values.resolve("nearest_distance", null) shouldBe null
        values.resolve("nothing", null) shouldBe null

        run("manna start common here")
        values.resolve("active_count", null) shouldBe "1"
        values.resolve("active_1_name", null)!!.isNotEmpty() shouldBe true
        listOf("x", "z", "area", "phase", "left").forEach { values.resolve("active_1_$it", null) shouldNotBe null }
        values.resolve("active_1_bogus", null) shouldBe null
        values.resolve("active_x_name", null) shouldBe null
        values.resolve("nearest_distance", admin) shouldBe "0"
        values.resolve("nearest_direction", admin) shouldNotBe null
        values.resolve("player_looted_today", admin) shouldBe "0"
        values.taken(admin.name, 2)
        values.taken(admin.name, 1)
        values.resolve("player_looted_today", admin) shouldBe "3"
        values.resolve("next_in", null) shouldNotBe null
        values.resolve("next_type", null) shouldNotBe null
    }

    @Test
    fun `without a running core every command says so`() {
        run("manna list") shouldBe listOf("no active drops")
        run("manna stop all") shouldBe listOf("Manna is not running")
        run("manna debug perf") shouldBe listOf("Manna is not running")
        run("manna schedule next x") shouldBe listOf("Manna is not running")
        run("manna next") shouldBe listOf("no drop is scheduled")
        run("manna notify on") shouldBe listOf("notifications on")
    }
}
