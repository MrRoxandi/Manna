package dev.roxandi.manna.core.location

import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.sqlite
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.core.storage.StoredPoint
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.LocationDef
import dev.roxandi.quill.testkit.SeededRandom
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldBeIn
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.bukkit.Chunk
import org.bukkit.Location
import org.bukkit.Material
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.world.WorldMock
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlin.math.hypot

class PointServiceTest {
    private lateinit var server: ServerMock
    private lateinit var world: WorldMock
    private val clock = VirtualClock()
    private val logged = mutableListOf<String>()
    private val logger =
        Logger.getAnonymousLogger().apply {
            useParentHandlers = false
            addHandler(
                object : Handler() {
                    override fun publish(record: LogRecord) {
                        logged += record.message
                    }

                    override fun flush() = Unit

                    override fun close() = Unit
                },
            )
        }
    private val occupied = mutableListOf<DropPoint>()
    private val pools = mutableListOf<StoredPoint>()

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        // MockBukkit loads no chunk asynchronously; this world answers at once, as a loaded chunk does on Paper.
        world =
            object : WorldMock(Material.GRASS_BLOCK, 3) {
                override fun getChunkAtAsync(
                    x: Int,
                    z: Int,
                    gen: Boolean,
                    urgent: Boolean,
                ): CompletableFuture<Chunk> = CompletableFuture.completedFuture(getChunkAt(x, z))

                // An abstract method of the newer Paper API that this MockBukkit does not know.
                override fun save(flush: Boolean) = Unit
            }.also {
                it.name = "world"
                server.addWorld(it)
            }
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun service() =
        PointService(PaperTerrainView(server), clock, SeededRandom(4), logger, { occupied }, { pools })

    private fun type(change: (LocationDef) -> LocationDef): DropType {
        val common = EXAMPLES_COMPILED.snapshot!!.drops.getValue("common")
        val area =
            common.locations.copy(
                minFromSpawn = 0,
                playersMin = 0,
                separation = 50,
                centerX = 0,
                centerZ = 0,
                radius = 200,
                biomesExclude = emptyList(),
                avoidClaims = false,
            )
        return common.copy(locations = change(area))
    }

    @Test
    @Tag("R-LOC-03")
    @Tag("R-LOC-07")
    fun `random_area finds a point on the surface inside its circle`() {
        val point = service().pick(type { it }, "schedule:test").get().shouldNotBeNull()

        point.world shouldBe "world"
        (hypot(point.x, point.z) <= 200.0) shouldBe true
        point.y.toInt() shouldBe world.getHighestBlockYAt(point.x.toInt(), point.z.toInt()) + 1
    }

    @Test
    @Tag("R-LOC-02")
    @Tag("R-LOC-03")
    fun `no point is MN-LOC-001 with the reasons, and an active drop keeps its separation`() {
        val far = type { it.copy(minFromSpawn = 10_000) }
        service().pick(far, "schedule:test").get().shouldBeNull()
        logged.single() shouldContain "MN-LOC-001"
        logged.single() shouldContain "spawn"

        occupied += DropPoint("world", 0.0, 64.0, 0.0)
        val crowded = type { it.copy(radius = 10, separation = 500) }
        service().pick(crowded, "schedule:test").get().shouldBeNull()
    }

    @Test
    @Tag("R-LOC-06")
    fun `a flare provider counts the offset from the caller and has no point without a world`() {
        val flare = EXAMPLES_COMPILED.snapshot!!.flares.getValue("signal_flare")
        val here = DropPoint("world", 100.0, 64.0, 100.0)
        val point = service().pickFrom(flare.drop, "flare:Alex", flare.locations.copy(avoidClaims = false), here).get()

        point.shouldNotBeNull()
        hypot(point.x - 100.0, point.z - 100.0) shouldBe (hypot(point.x - 100.0, point.z - 100.0).coerceIn(19.0, 41.0))
        service().pickFrom(flare.drop, "flare:Alex", flare.locations, here.copy(world = "missing")).get().shouldBeNull()
    }

    @Test
    @Tag("R-LOC-01")
    fun `a provider without a world or with a missing world gives no point`() {
        service().pick(type { it.copy(worlds = emptyList()) }, "schedule:test").get().shouldBeNull()
        service().pick(type { it.copy(worlds = listOf("missing")) }, "schedule:test").get().shouldBeNull()
        service().pick(type { it.copy(provider = "region") }, "schedule:test").get().shouldBeNull()
    }

    @Test
    @Tag("R-LOC-04")
    fun `a pool picks its points, which outlive a restart`(
        @TempDir dir: Path,
    ) {
        val database = sqlite(dir)
        database.savePoint(StoredPoint("arena", "a", "world", 10.0, 70.0, 10.0, weight = 3.0))
        database.savePoint(StoredPoint("arena", "b", "world", 100.0, 70.0, 100.0))
        database.savePoint(StoredPoint("other", "c", "world", 500.0, 70.0, 500.0))
        database.removePoint("arena", "missing") shouldBe false
        database.close()
        val reopened = sqlite(dir)
        pools += reopened.loadPoints()
        pools.size shouldBe 3

        val arena = type { it.copy(provider = "pool", pool = "arena", id = "arena") }
        val picks = (1..20).map { service().pick(arena, "schedule:test").get().shouldNotBeNull() }
        picks.forEach { it.x shouldBeIn listOf(10.0, 100.0) }
        picks.forEach { it.y shouldBe 70.0 }

        reopened.removePoint("arena", "a") shouldBe true
        reopened.loadPoints().map { it.id } shouldBe listOf("b", "c")
        reopened.close()
    }

    @Test
    @Tag("R-LOC-05")
    fun `near_player centers on a player and stays in the ring`() {
        val steve = server.addPlayer("Steve")
        steve.teleport(Location(world, 1_000.0, 70.0, 1_000.0))
        val near =
            type {
                it.copy(
                    provider = "near_player",
                    ring =
                        dev.roxandi.quill.core.value
                            .QRange(20.0, 40.0),
                )
            }

        val point = service().pick(near, "schedule:test").get().shouldNotBeNull()
        val distance = hypot(point.x - 1_000, point.z - 1_000)
        (distance in 18.0..42.0) shouldBe true
    }
}
