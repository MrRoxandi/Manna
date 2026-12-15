// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.RevealStep
import dev.roxandi.manna.engine.machine.RevealedItem
import dev.roxandi.quill.core.Diagnostic
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.shouldBe
import org.bukkit.Location
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.world.WorldMock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

@Tag("R-COND-01")
@Tag("R-COND-02")
class ConditionsTest {
    private lateinit var server: ServerMock
    private lateinit var world: WorldMock
    private val clock = VirtualClock()
    private val warnings = mutableListOf<Diagnostic>()
    private val conditions by lazy { Conditions(clock) { warnings += it } }
    private val catalog = SnapshotCatalog(EXAMPLES_COMPILED.snapshot!!, EXAMPLES_COMPILED.handlers)
    private val point = DropPoint("world", 10.0, 64.0, 0.0)

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        world = server.addSimpleWorld("world")
        world.time = 14_000
        world.setStorm(true)
        // A Friday evening in Moscow.
        clock.setZoned(ZonedDateTime.of(2026, 12, 11, 20, 30, 0, 0, ZoneId.of("Europe/Moscow")))
        server.addPlayer("Steve").teleport(Location(world, 12.0, 64.0, 0.0))
        server.addPlayer("Alex").teleport(Location(world, 40.0, 64.0, 0.0))
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun facts() =
        FactsCollector(server, clock, serverRandom(7), LoadMeter({ 19.5 }, { 4.0 })) {
            Instant.ofEpochMilli(clock.nowMillis + 60_000)
        }.collect(
            DropCounts(
                activeByType = mapOf("common" to 2),
                lastEndedAt = mapOf("rare" to clock.nowMillis - 5_000),
                lootedToday = mapOf("common" to 3),
            ),
        )

    private val spawn = SpawnFacts(point, "minecraft:plains", "overworld", 10.0, "schedule:evening")

    private fun drop(): ActiveDrop {
        val type = EXAMPLES_COMPILED.snapshot!!.drops.getValue("common")
        val step = RevealStep(at = 0, slot = 4, itemIndex = 0, itemName = "diamond", amount = 1)
        return ActiveDrop(
            id = DropId("common-1"),
            type = type,
            context = catalog.context(type).copy(lootTotal = 5),
            typeHash = 0,
            point = point,
            seed = 1,
            caller = "schedule:evening",
            state =
                DropState(
                    "common-1",
                    phase = DropPhase.REVEALING,
                    since = clock.nowMillis - 2_000,
                    createdAt = clock.nowMillis - 60_000,
                    deadline = null,
                    nextStep = 2,
                    revealedSlots = mapOf(4 to RevealedItem(step, clock.nowMillis)),
                    viewers = setOf("Steve"),
                    nearby = mapOf("Steve" to 2.0, "Alex" to 30.0),
                    opener = "Steve",
                ),
        )
    }

    @Test
    @Tag("R-BRG-03")
    fun `papi and placeholder ask the bridge`() {
        conditions.bridge =
            { word, text ->
                if (word == "papi" &&
                    text == "%x%"
                ) {
                    "yes"
                } else if (word == "placeholder") {
                    "<${text.length}>"
                } else {
                    null
                }
            }
        val context = ConditionContext(facts())

        conditions.test(ConditionKind.SCHEDULE, "papi('%x%') == 'yes'", context) shouldBe true
        conditions.test(ConditionKind.SCHEDULE, "papi('%y%') == 'yes'", context) shouldBe false
        conditions.test(ConditionKind.SCHEDULE, "placeholder('abc') == '<3>'", context) shouldBe true
        conditions.formula("papi('%x%') == 'yes' ? 5 : 1", context) shouldBe 5.0
    }

    @Test
    @Tag("R-BRG-02")
    fun `region_flag and in_region read the bridge at the point and are false without it`() {
        val none = ConditionContext(facts(), SpawnFacts(point, "plains", "overworld", 10.0, "test"))
        val with =
            ConditionContext(
                facts(),
                SpawnFacts(
                    point,
                    "plains",
                    "overworld",
                    10.0,
                    "test",
                    regionFlag = { if (it == "pvp") true else null },
                    inRegion = { it == "spawn" },
                    claimed = { true },
                ),
            )

        conditions.test(ConditionKind.SPAWN, "region_flag('pvp')", none) shouldBe false
        conditions.test(ConditionKind.SPAWN, "in_region('spawn')", none) shouldBe false
        conditions.test(ConditionKind.SPAWN, "claimed()", none) shouldBe false
        conditions.test(ConditionKind.SPAWN, "claimed()", with) shouldBe true
        conditions.test(ConditionKind.SPAWN, "region_flag('pvp') && in_region('spawn')", with) shouldBe true
        conditions.test(ConditionKind.SPAWN, "region_flag('other') || in_region('elsewhere')", with) shouldBe false
    }

    @Test
    @Tag("R-BRG-01")
    fun `a word of a bridge that is not there is false and reported once`() {
        val missing = mutableListOf<String>()
        conditions.onMissingBridge = { missing += it }
        val context = ConditionContext(facts())

        conditions.test(ConditionKind.SCHEDULE, "papi('%x%') == 'yes'", context) shouldBe false
        conditions.test(ConditionKind.SCHEDULE, "papi('%x%') == 'no'", context) shouldBe false
        conditions.test(ConditionKind.SCHEDULE, "placeholder('<x>') == 'yes'", context) shouldBe false

        missing shouldBe listOf("papi", "placeholder")
        conditions.test(ConditionKind.SCHEDULE, "online >= 2", context) shouldBe true
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        delimiter = '|',
        value = [
            "online == 2",
            "max_players > 0",
            "tps == 19.5 && mspt == 4",
            "uptime > 0",
            "active_total == 2 && active('common') == 2 && active('rare') == 0",
            "since_last('rare') == 5000 && since_last('legendary') > 1000000000",
            "looted_today('common') == 3 && looted_today('rare') == 0",
            "time_in('18:00-23:00') && !time_in('08:00-09:00')",
            "day_in('FRI') && !day_in('MON')",
            "players_in_world('world') == 2 && players_in_world('nowhere') == 0",
            "permission_count('manna.nothing') == 0",
            "game_time('world') == 'night'",
            "weather('world') == 'rain'",
            "moon_phase('world') == 'full'",
            "restart_soon(120000) && !restart_soon(30000)",
            "random() >= 0 && random() < 1",
        ],
    )
    @Tag("R-COND-04")
    @Tag("R-COND-05")
    fun `always`(text: String) {
        conditions.test(ConditionKind.SCHEDULE, text, ConditionContext(facts())) shouldBe true
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        delimiter = '|',
        value = [
            "loc.world == 'world' && loc.x == 10 && loc.y == 64 && loc.z == 0",
            "biome == 'minecraft:plains'",
            "dimension == 'overworld'",
            "distance_to_spawn == 10",
            "caller == 'schedule:evening'",
            "players_near(5) == 1 && players_near(50) == 2",
            "weather == 'rain' && game_time == 'night' && moon_phase == 'full'",
            "online == 2",
        ],
    )
    fun `spawn`(text: String) {
        conditions.test(ConditionKind.SPAWN, text, ConditionContext(facts(), spawn)) shouldBe true
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        delimiter = '|',
        value = [
            "drop.id == 'common-1' && drop.type == 'common' && drop.tier == 'common'",
            "drop.age == 60000",
            "phase == 'revealing' && phase_age == 2000",
            "viewers == 1",
            "nearby == 1",
            "loot_total == 5 && loot_revealed == 2 && loot_left == 4",
            "opener == 'Steve'",
            "!announce.precise",
            "biome == 'minecraft:plains' && online == 2",
        ],
    )
    fun `drop`(text: String) {
        val context = ConditionContext(facts(), spawn, drop(), clock.nowMillis)
        conditions.test(ConditionKind.DROP, text, context) shouldBe true
    }

    @Test
    fun `a name of another context, a text that does not compile and a failure are false`() {
        conditions.test(ConditionKind.SCHEDULE, "biome == 'x'", ConditionContext(facts(), spawn)) shouldBe false
        conditions.test(ConditionKind.SPAWN, "phase == 'open'", ConditionContext(facts(), spawn, drop())) shouldBe false
        conditions.test(ConditionKind.SCHEDULE, "online >", ConditionContext(facts())) shouldBe false
        conditions.test(ConditionKind.SPAWN, "biome == 'x'", ConditionContext(facts())) shouldBe false
        warnings.size shouldBe 1
        conditions.all(ConditionKind.SCHEDULE, listOf("online == 2", "online > 5"), ConditionContext(facts())) shouldBe
            false
        conditions.all(ConditionKind.SCHEDULE, emptyList(), ConditionContext(facts())) shouldBe true
    }

    @Test
    @Tag("R-SCH-05")
    fun `a formula gives its value, and nothing when it fails`() {
        conditions.formula("online > 1 ? 10 : 0", ConditionContext(facts())) shouldBe 10.0
        conditions.formula("online >", ConditionContext(facts())) shouldBe null
    }
}
