// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.engine.domain.MannaConfig
import dev.roxandi.manna.engine.schedule.WorldFacts
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import org.bukkit.Location
import org.bukkit.Server
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.plugin.PluginMock
import org.mockbukkit.mockbukkit.world.WorldMock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

@Tag("R-COND-03")
class ServerFactsTest {
    private lateinit var server: ServerMock
    private lateinit var plugin: PluginMock
    private lateinit var world: WorldMock
    private lateinit var nether: WorldMock
    private val clock = VirtualClock()
    private var mspt = 4.0
    private val load = LoadMeter({ 19.5 }, { mspt })
    private var restartAt: Instant? = null

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        plugin = MockBukkit.createMockPlugin("Manna")
        world = server.addSimpleWorld("world")
        nether = server.addSimpleWorld("world_nether")
        // A Friday evening in Moscow.
        clock.setZoned(ZonedDateTime.of(2026, 12, 11, 20, 30, 0, 0, ZoneId.of("Europe/Moscow")))
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun collect(drops: DropCounts = DropCounts()) =
        FactsCollector(server, clock, serverRandom(7), load) { restartAt }.collect(drops)

    @Test
    fun `regional facts keep positions and permissions until the next complete sample`() {
        val steve = server.addPlayer("Steve")
        steve.addAttachment(plugin, "manna.vip", true)
        val facts = FactsCollector(server, clock, serverRandom(7), load) { restartAt }
        val scheduler = MannaScheduler(plugin, folia = false)
        facts.refresh(scheduler).join()
        steve.teleport(Location(nether, 5.0, 70.0, 5.0))
        steve.addAttachment(plugin, "manna.vip", false)
        facts.collect().playersInWorld("world") shouldBe 1
        facts.collect().permissionCount("manna.vip") shouldBe 1
        facts.refresh(scheduler).join()
        facts.collect().playersInWorld("world_nether") shouldBe 1
        facts.collect().permissionCount("manna.vip") shouldBe 0
    }

    @Test
    fun `players are counted online, per world and by permission, with their positions`() {
        val steve = server.addPlayer("Steve")
        val alex = server.addPlayer("Alex")
        alex.teleport(Location(nether, 10.0, 70.0, 5.0))
        steve.addAttachment(plugin, "manna.vip", true)
        alex.addAttachment(plugin, "manna.vip", false)

        val facts = collect()

        facts.online shouldBe 2
        facts.maxPlayers shouldBe server.maxPlayers
        facts.playersInWorld("world") shouldBe 1
        facts.playersInWorld("world_nether") shouldBe 1
        facts.playersInWorld("unknown") shouldBe 0
        facts.permissionCount("manna.vip") shouldBe 1
        val placed = facts.players.single { it.name == "Alex" }
        placed.world shouldBe "world_nether"
        placed.x shouldBe 10.0
        facts.worlds shouldContainExactly listOf("world", "world_nether")
    }

    @Test
    fun `weather is clear, rain or thunder`() {
        nether.setStorm(true)
        world.setStorm(true)
        world.isThundering = true

        val facts = collect()

        facts.weather("world") shouldBe "thunder"
        facts.weather("world_nether") shouldBe "rain"
        server.addSimpleWorld("dry")
        collect().weather("dry") shouldBe "clear"
        facts.weather("unknown") shouldBe ""
    }

    @Test
    fun `game time follows the hour of the world`() {
        mapOf(
            0L to "day",
            11_999L to "day",
            12_000L to "dusk",
            13_000L to "night",
            22_999L to "night",
            23_000L to "dawn",
        ).forEach { (time, expected) ->
            world.time = time
            collect().gameTime("world") shouldBe expected
        }
        collect().gameTime("unknown") shouldBe ""
    }

    @Test
    fun `the moon phase follows the day of the world`() {
        val phases =
            (0L until 9L).map { day ->
                world.fullTime = day * 24_000 + 6_000
                collect().moonPhase("world")
            }

        phases shouldContainExactly
            listOf(
                "full",
                "waning_gibbous",
                "last_quarter",
                "waning_crescent",
                "new",
                "waxing_crescent",
                "first_quarter",
                "waxing_gibbous",
                "full",
            )
        collect().moonPhase("unknown") shouldBe ""
    }

    @Test
    @Tag("R-COND-05")
    fun `tps and mspt are averages of the last minute`() {
        collect().tps shouldBe 19.5
        collect().mspt shouldBe 4.0

        mspt = 10.0
        load.sample()
        mspt = 20.0
        load.sample()
        collect().mspt shouldBe 15.0
        mspt = 40.0
        repeat(LoadMeter.SAMPLES) { load.sample() }
        collect().mspt shouldBe 40.0
    }

    @Test
    @Tag("R-COND-05")
    fun `the load of a real server is Paper's minute tps and its tick average`() {
        val paper =
            mockk<Server> {
                every { tps } returns doubleArrayOf(19.0, 18.0, 17.0)
                every { averageTickTime } returns 3.0
            }

        val meter = LoadMeter.of(paper)

        meter.tps shouldBe 19.0
        meter.mspt shouldBe 3.0
    }

    @Test
    fun `time and day are read in the zone of the clock`() {
        val facts = collect()

        facts.timeIn("18:00-23:00") shouldBe true
        facts.timeIn("22:00-02:00") shouldBe false
        facts.timeIn("not a window") shouldBe false
        facts.dayIn("MON-FRI") shouldBe true
        facts.dayIn("sat,sun") shouldBe false
        facts.uptime shouldBeGreaterThan 0
    }

    @Test
    @Tag("R-COND-04")
    fun `restart_soon is true only before a known restart closer than the duration`() {
        collect().restartSoon(3_600_000) shouldBe false

        restartAt = Instant.ofEpochMilli(clock.nowMillis + 600_000)
        collect().restartSoon(3_600_000) shouldBe true
        collect().restartSoon(600_000) shouldBe false

        restartAt = Instant.ofEpochMilli(clock.nowMillis - 1)
        collect().restartSoon(3_600_000) shouldBe false
    }

    @Test
    fun `the drop counters come from the drop manager`() {
        val drops =
            DropCounts(
                activeByType = mapOf("common" to 2, "legendary" to 1),
                activeByWorld = mapOf("world" to 3),
                lastEndedAt = mapOf("common" to clock.nowMillis - 90_000),
                lootedToday = mapOf("common" to 4, "legendary" to 1),
            )

        val facts = collect(drops)

        facts.activeTotal shouldBe 3
        facts.active("common") shouldBe 2
        facts.active("rare") shouldBe 0
        facts.activeIn("world") shouldBe 3
        facts.activeIn("world_nether") shouldBe 0
        facts.sinceLast("common") shouldBe 90_000
        facts.sinceLast("rare") shouldBe WorldFacts.NEVER
        facts.lootedToday("common") shouldBe 4
        facts.lootedToday("rare") shouldBe 0
        facts.lootedToday() shouldBe 5
    }

    @Test
    fun `a snapshot does not change when the world does`() {
        val facts = collect()
        world.setStorm(true)
        server.addPlayer("Late")

        facts.weather("world") shouldBe "clear"
        facts.online shouldBe 0
    }

    @Test
    fun `the stream of a snapshot depends on the seed and the moment`() {
        val first = collect().random.nextDouble()
        collect().random.nextDouble() shouldBe first

        clock.advanceTicks(1)
        collect().random.nextDouble() shouldNotBe first
    }

    @Test
    fun `the server clock takes the configured zone and falls back on an unknown one`() {
        val warnings = mutableListOf<String>()

        serverClock(MannaConfig.defaults().copy(timezone = "Europe/Moscow")) { warnings += it }.zone shouldBe
            ZoneId.of("Europe/Moscow")
        serverClock(MannaConfig.defaults(), warnings::add).zone shouldBe ZoneId.systemDefault()
        serverClock(MannaConfig.defaults().copy(timezone = "Mars/Olympus"), warnings::add).zone shouldBe
            ZoneId.systemDefault()

        warnings.single() shouldContain "Mars/Olympus"
    }

    @Test
    fun `the server stream is reproducible from its seed and fresh by default`() {
        serverRandom(42).nextDouble() shouldBe serverRandom(42).nextDouble()
        serverRandom().nextDouble() shouldNotBe serverRandom().nextDouble()
    }
}
