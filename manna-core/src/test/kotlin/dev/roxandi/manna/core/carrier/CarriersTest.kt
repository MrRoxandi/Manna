// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.carrier

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.provider.CarrierType
import dev.roxandi.manna.api.provider.VisualProvider
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.RecordingLogger
import dev.roxandi.manna.core.action.Lang
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.DropText
import dev.roxandi.manna.core.runtime.SnapshotCatalog
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.carrier.FallPath
import dev.roxandi.manna.engine.content.MannaCategories
import dev.roxandi.manna.engine.domain.CarrierKind
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.VisualKind
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Location
import org.bukkit.Particle
import org.bukkit.World
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Entity
import org.bukkit.entity.Interaction
import org.bukkit.entity.ItemDisplay
import org.bukkit.entity.TextDisplay
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.world.EntitiesLoadEvent
import org.bukkit.persistence.PersistentDataType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.world.WorldMock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class CarriersTest {
    private lateinit var server: ServerMock
    private lateinit var world: WorldMock
    private lateinit var fake: RecordingCarrierWorld
    private lateinit var carriers: Carriers
    private val clock = VirtualClock()
    private val active = mutableSetOf<String>()
    private val catalog = SnapshotCatalog(EXAMPLES_COMPILED.snapshot!!, EXAMPLES_COMPILED.handlers)

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        world = server.addSimpleWorld("world")
        fake = RecordingCarrierWorld(server)
        carriers = Carriers(server, fake, clock, RecordingLogger(), isActive = { it in active })
        server.pluginManager.registerEvents(carriers, MockBukkit.createMockPlugin("Manna"))
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun type(id: String = "legendary"): DropType = EXAMPLES_COMPILED.snapshot!!.drops.getValue(id)

    private fun drop(
        id: String = "d1",
        type: DropType = type(),
        phase: DropPhase = DropPhase.FALLING,
        point: DropPoint = DropPoint("world", 10.0, 64.0, 20.0),
    ): ActiveDrop =
        ActiveDrop(
            id = DropId(id),
            type = type,
            context = catalog.context(type),
            typeHash = 0,
            point = point,
            seed = 1,
            caller = "test",
            state = DropState(id, phase = phase, since = clock.nowMillis, deadline = clock.nowMillis + 60_000),
        ).also { active += id }

    private fun ActiveDrop.enter(
        phase: DropPhase,
        vararg intents: Intent,
    ) {
        state = state.copy(phase = phase, since = clock.nowMillis)
        carriers.apply(this, intents.toList())
    }

    private fun marked(): List<Entity> = server.entities.filter { Carriers.dropOf(it) != null }

    private fun crate(): BlockDisplay =
        server.entities.filterIsInstance<BlockDisplay>().first {
            it.transformation.scale.y <
                2
        }

    @Test
    @Tag("R-CAR-02")
    fun `region dispatch keeps spawn landing and cleanup ordered without reading later drop state`() {
        val work = mutableListOf<() -> Unit>()
        carriers =
            Carriers(server, fake, clock, RecordingLogger(), isActive = { true }, region = { at, action ->
                at.blockX shouldBe 10
                at.blockZ shouldBe 20
                work += action
            })
        val drop = drop()
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        val spawning = work.size
        drop.enter(DropPhase.LANDED, Intent.Land)
        val landing = work.size
        drop.enter(DropPhase.ENDED, Intent.Cleanup)
        marked().shouldBeEmpty()
        work.take(spawning).forEach { it() }
        marked().filterIsInstance<ItemDisplay>() shouldHaveSize 1
        work.subList(spawning, landing).forEach { it() }
        marked().filterIsInstance<Interaction>() shouldHaveSize 1
        work.drop(landing).forEach { it() }
        marked().shouldBeEmpty()
    }

    @Test
    @Tag("R-CAR-01")
    fun `a sky crate has at most six entities, all marked and not saved`() {
        val drop = drop()
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        drop.enter(DropPhase.LANDED, Intent.Land)

        val entities = marked()
        entities.size shouldBeLessThanOrEqual 6
        // Crate and beam, hologram, interaction.
        entities.filterIsInstance<BlockDisplay>() shouldHaveSize 2
        entities.filterIsInstance<TextDisplay>() shouldHaveSize 1
        entities.forEach {
            it.persistentDataContainer.get(Carriers.KEY, PersistentDataType.STRING) shouldBe "d1"
            it.isPersistent shouldBe false
            it.isInvulnerable shouldBe true
        }
        // The crate and the beam are block displays; the parachute went with the landing.
        server.entities.filterIsInstance<ItemDisplay>().shouldBeEmpty()
        server.entities.filterIsInstance<Interaction>() shouldHaveSize 1
    }

    @Test
    @Tag("R-CAR-02")
    fun `the falling crate follows the path in time`() {
        val drop = drop()
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        val parachute = server.entities.filterIsInstance<ItemDisplay>().single()
        // The mock world is low: the start is cut two blocks under its top.
        val path = FallPath.of(drop.type.carrier, minOf(120.0, world.maxHeight - 2 - 64.0))
        crate().location.y shouldBe (64.0 + path.height plusOrMinus 1.0)

        for (tick in 1L..200L) {
            clock.advance(50.milliseconds)
            carriers.tick(tick)
        }
        val expected = 64.0 + path.heightAt(10_000)
        crate().location.y shouldBe (expected plusOrMinus 1.0)
        parachute.location.y shouldBe (expected + 1.6 plusOrMinus 1.0)
        crate().teleportDuration shouldBe 4
        crate().location.x shouldBe 10.5
        crate().location.z shouldBe 20.5
    }

    @Test
    @Tag("R-CAR-02")
    fun `an addon carrier decides the height of the falling crate`() {
        carriers =
            Carriers(server, fake, clock, RecordingLogger(), isActive = { true }, custom = { id ->
                CarrierType { progress, _ -> (progress - 1) * 10 }.takeIf { id == "balloon" }
            })
        val type = type()
        val drop = drop(type = type.copy(carrier = type.carrier.copy(motion = "balloon")))
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        crate().location.y shouldBe (54.0 plusOrMinus 1.0)

        clock.advance(600.seconds)
        carriers.tick(type.carrier.updateEvery.ticks)

        crate().location.y shouldBe (64.0 plusOrMinus 1.0)
    }

    @Test
    @Tag("R-CAR-06")
    fun `the hologram distinguishes locked ready opening revealing and open`() {
        val lang = Lang(EXAMPLES_COMPILED.snapshot!!.trees[MannaCategories.LANG].orEmpty(), "en") { error(it) }
        carriers =
            Carriers(server, fake, clock, RecordingLogger(), isActive = { it in active }, text = lang::find)
        val drop = drop()
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        server.entities.filterIsInstance<TextDisplay>().shouldBeEmpty()

        drop.enter(DropPhase.LANDED, Intent.Land)
        val hologram = server.entities.filterIsInstance<TextDisplay>().single()
        hologram.billboard shouldBe org.bukkit.entity.Display.Billboard.CENTER
        hologram.isSeeThrough shouldBe false
        hologram.isShadowed shouldBe true
        plain(hologram).lines().first() shouldBe "Legendary cargo"
        plain(hologram) shouldContain "01:00"

        // A countdown redraw does not replace the display.
        clock.advance(30.seconds)
        carriers.visuals(20)
        plain(hologram) shouldContain "00:30"
        server.entities.filterIsInstance<TextDisplay>().single() shouldBe hologram

        plain(hologram) shouldContain "Unlocks in 00:30"
        drop.state = drop.state.copy(unlocked = true)
        carriers.apply(drop, listOf(Intent.FireEvent("unlock")))
        plain(hologram) shouldContain "Right-click to open"
        drop.enter(DropPhase.OPENING)
        plain(hologram) shouldContain "Being opened"
        drop.enter(DropPhase.REVEALING)
        plain(hologram) shouldContain "Loot is appearing"
        drop.enter(DropPhase.OPEN)
        plain(hologram) shouldContain "Closes in 00:30"
    }

    @Test
    @Tag("R-CAR-06")
    fun `a guarded crate displays the server language and no lock countdown`() {
        val lang = Lang(EXAMPLES_COMPILED.snapshot!!.trees[MannaCategories.LANG].orEmpty(), "ru") { error(it) }
        carriers =
            Carriers(server, fake, clock, RecordingLogger(), isActive = { it in active }, text = lang::find)
        val type = type()
        val guarded = type.phases.copy(landed = type.phases.landed.copy(lockUntilGuardsDead = true))
        val drop = drop(type = type.copy(phases = guarded))
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        drop.enter(DropPhase.LANDED, Intent.Land)

        val message = plain(server.entities.filterIsInstance<TextDisplay>().single())
        message shouldContain "Победи охрану"
        message.contains("01:00") shouldBe false
    }

    @Test
    @Tag("R-CAR-06")
    fun `custom holograms can still format the original phase and clock placeholders`() {
        val drop = drop(phase = DropPhase.LANDED)
        val rendered = DropText.render("{phase.label} {phase.left}", drop, clock.nowMillis)
        PlainTextComponentSerializer.plainText().serialize(rendered) shouldBe "landed 01:00"
    }

    @Test
    @Tag("R-CAR-05")
    fun `the beam shows in the phases of while`() {
        val drop = drop()
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        val beam = server.entities.filterIsInstance<BlockDisplay>().single { it.transformation.scale.y > 2 }
        beam.transformation.scale.y shouldBe 64f
        beam.isGlowing shouldBe true

        drop.enter(DropPhase.OPEN)
        server.entities
            .filterIsInstance<BlockDisplay>()
            .filter { it.transformation.scale.y > 2 }
            .shouldBeEmpty()
    }

    @Test
    @Tag("R-CAR-07")
    fun `the trail smokes while the crate falls`() {
        val drop = drop()
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        carriers.visuals(4)
        carriers.visuals(5)
        fake.particles shouldContainExactly listOf(Particle.CAMPFIRE_SIGNAL_SMOKE to 160)

        drop.enter(DropPhase.LANDED, Intent.Land)
        carriers.visuals(8)
        fake.particles shouldHaveSize 1
    }

    @Test
    @Tag("R-DROP-04")
    fun `the chunk is held from the fall to the cleanup, once per chunk`() {
        val first = drop("a")
        val second = drop("b", point = DropPoint("world", 12.0, 64.0, 21.0))
        first.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        second.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        fake.tickets shouldBe setOf(Triple("world", 0, 1))

        first.enter(DropPhase.ENDED, Intent.Cleanup)
        fake.tickets shouldBe setOf(Triple("world", 0, 1))
        second.enter(DropPhase.ENDED, Intent.Cleanup)
        fake.tickets.shouldBeEmpty()
        marked().shouldBeEmpty()
        carriers.size shouldBe 0
    }

    @Test
    @Tag("R-CAR-03")
    fun `an appearing carrier stands on the ground at once`() {
        val type =
            type(
                "common",
            ).let { it.copy(carrier = it.carrier.copy(type = CarrierKind.APPEAR, parachute = null)) }
        val drop = drop(type = type, phase = DropPhase.LANDED)
        drop.enter(DropPhase.LANDED, Intent.SpawnCarrier, Intent.Land)
        crate().location.y shouldBe 64.0
        server.entities.filterIsInstance<Interaction>() shouldHaveSize 1
    }

    @Test
    @Tag("R-PERS-04")
    fun `an entity of a drop that is gone is removed when its chunk loads`() {
        val drop = drop()
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        val orphan =
            world.spawn(Location(world, 0.0, 70.0, 0.0), BlockDisplay::class.java) {
                it.persistentDataContainer.set(Carriers.KEY, PersistentDataType.STRING, "gone")
            }
        val stranger = world.spawn(Location(world, 0.0, 70.0, 0.0), BlockDisplay::class.java)

        server.pluginManager.callEvent(EntitiesLoadEvent(world.getChunkAt(0, 0), listOf(orphan, stranger, crate())))

        orphan.isValid shouldBe false
        stranger.isValid shouldBe true
        crate().isValid shouldBe true
    }

    @Test
    @Tag("R-PROT-09")
    fun `the entities of a drop take no damage`() {
        val drop = drop()
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        val event = EntityDamageEvent(crate(), EntityDamageEvent.DamageCause.FIRE, damage(), 1.0)
        server.pluginManager.callEvent(event)
        event.isCancelled shouldBe true

        val other = world.spawn(Location(world, 0.0, 70.0, 0.0), BlockDisplay::class.java)
        val free = EntityDamageEvent(other, EntityDamageEvent.DamageCause.FIRE, damage(), 1.0)
        server.pluginManager.callEvent(free)
        free.isCancelled shouldBe false
    }

    @Test
    @Tag("R-CAR-04")
    fun `a model bridge draws the crate and plays the animation of each phase`() {
        val calls = mutableListOf<String>()
        val models =
            object : VisualProvider {
                override fun spawn(
                    dropId: DropId,
                    location: Location,
                    model: String,
                ) = model == "crate"

                override fun animate(
                    dropId: DropId,
                    animation: String,
                ): Boolean {
                    calls += animation
                    return true
                }

                override fun move(
                    dropId: DropId,
                    location: Location,
                ) {
                    calls += "move"
                }

                override fun remove(dropId: DropId) {
                    calls += "remove"
                }
            }
        carriers = Carriers(server, fake, clock, RecordingLogger(), isActive = { it in active }, models = { models })
        val type =
            type("common").let {
                it.copy(
                    carrier =
                        it.carrier.copy(
                            visual = it.carrier.visual.copy(type = VisualKind.MODEL, model = "crate"),
                            parachute = null,
                        ),
                )
            }
        val drop = drop(type = type)
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        drop.enter(DropPhase.LANDED, Intent.Land)
        drop.enter(DropPhase.OPEN)
        drop.enter(DropPhase.OPEN, Intent.FireEvent("looted", emptyMap(), emptyMap()))
        drop.enter(DropPhase.ENDED, Intent.Cleanup)

        calls.filter { it != "move" } shouldBe listOf("fall", "land", "open", "empty", "remove")
        server.entities.filterIsInstance<BlockDisplay>().shouldHaveSize(0)

        val unknown =
            type.copy(carrier = type.carrier.copy(visual = type.carrier.visual.copy(model = "nothing")))
        val other = drop(id = "d2", type = unknown, phase = DropPhase.LANDED)
        other.enter(DropPhase.LANDED, Intent.SpawnCarrier)
        server.entities.filterIsInstance<BlockDisplay>().isNotEmpty() shouldBe true
    }

    @Test
    @Tag("R-PERS-02")
    fun `a restored drop stands on the ground and one not yet falling has no carrier`() {
        val landed = drop("a", phase = DropPhase.REVEALING)
        val waiting = drop("b", phase = DropPhase.ANNOUNCED)
        carriers.restore(listOf(landed, waiting))

        carriers.view(landed.id).shouldNotBeNull()
        carriers.view(waiting.id).shouldBeNull()
        crate().location.y shouldBe 64.0
        server.entities.filterIsInstance<Interaction>() shouldHaveSize 1
        server.entities.filterIsInstance<TextDisplay>() shouldHaveSize 1

        carriers.clear()
        marked().shouldBeEmpty()
    }

    @Test
    fun `a drop in a world that is not loaded has no carrier`() {
        val drop = drop(point = DropPoint("nether", 0.0, 64.0, 0.0))
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        carriers.view(drop.id).shouldBeNull()
        fake.tickets.shouldBeEmpty()
    }

    @Test
    fun `the crate starts under the top of the world`() {
        val drop = drop(point = DropPoint("world", 0.0, world.maxHeight - 10.0, 0.0))
        drop.enter(DropPhase.FALLING, Intent.SpawnCarrier)
        crate().location.y shouldBe (world.maxHeight - 2.0 plusOrMinus 0.01)
        crate() shouldNotBe null
    }

    @Suppress("DEPRECATION", "removal")
    private fun damage() =
        org.bukkit.damage.DamageSource
            .builder(org.bukkit.damage.DamageType.ON_FIRE)
            .build()

    private fun plain(display: TextDisplay): String = PlainTextComponentSerializer.plainText().serialize(display.text())
}

/** Spawns through MockBukkit, which has no text display; records chunk tickets and particles. */
internal class RecordingCarrierWorld(
    private val server: ServerMock,
) : CarrierWorld {
    val tickets = mutableSetOf<Triple<String, Int, Int>>()
    val particles = mutableListOf<Pair<Particle, Int>>()

    override fun <T : Entity> spawn(
        location: Location,
        type: Class<T>,
        init: (T) -> Unit,
    ): T {
        if (type != TextDisplay::class.java) return location.world.spawn(location, type) { init(it) }
        val display = TextDisplayMock(server)
        display.location = location
        @Suppress("UNCHECKED_CAST")
        init(display as T)
        server.registerEntity(display)
        return display
    }

    override fun hold(
        world: World,
        chunkX: Int,
        chunkZ: Int,
        held: Boolean,
    ) {
        val chunk = Triple(world.name, chunkX, chunkZ)
        if (held) tickets += chunk else tickets -= chunk
    }

    override fun particles(
        location: Location,
        particle: Particle,
        count: Int,
        viewDistance: Int,
    ) {
        particles += particle to viewDistance
    }
}
