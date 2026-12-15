// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.flare

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.CreateResult
import dev.roxandi.manna.core.runtime.SnapshotCatalog
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.domain.FlareDef
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Material
import org.bukkit.block.BlockFace
import org.bukkit.event.block.Action
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.persistence.PersistentDataType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration.Companion.minutes

@Tag("S-12")
class FlaresTest {
    private lateinit var server: ServerMock
    private lateinit var alex: PlayerMock
    private val clock = VirtualClock()
    private var flare: FlareDef = EXAMPLES_COMPILED.snapshot!!.flares.getValue("signal_flare")
    private var holds = true
    private var point: DropPoint? = DropPoint("world", 30.0, 64.0, 0.0)
    private var refusal: String? = null
    private val created = mutableListOf<String>()
    private val used = mutableListOf<String>()
    private val cancelled = mutableListOf<String>()
    private var texts = mapOf<String, String>()

    private val host =
        object : FlareHost {
            override val flares get() = mapOf(flare.id to flare)

            override fun holds(
                flare: FlareDef,
                point: DropPoint,
                caller: String,
            ) = holds

            override fun pick(
                flare: FlareDef,
                caller: String,
                from: DropPoint,
            ) = CompletableFuture.completedFuture(point)

            override fun create(
                flare: FlareDef,
                point: DropPoint,
                caller: String,
                pay: () -> Boolean,
            ): CreateResult {
                val denied = refusal ?: if (pay()) null else "payment failed"
                denied?.let { return CreateResult.Refused(it) }
                created += caller
                val type = flare.drop
                return CreateResult.Created(
                    ActiveDrop(
                        DropId("d"),
                        type,
                        SnapshotCatalog(EXAMPLES_COMPILED.snapshot!!, emptyMap()).context(type),
                        0,
                        point,
                        1,
                        caller,
                        DropState("d", DropPhase.FALLING, 0, 0, null),
                    ),
                )
            }

            override fun used(
                flare: FlareDef,
                drop: ActiveDrop,
                player: String,
            ) {
                used += player
            }

            override fun onMain(task: () -> Unit) = task()

            override fun forPlayer(
                player: org.bukkit.entity.Player,
                task: () -> Unit,
            ) = task()

            override fun cancel(drop: ActiveDrop) {
                cancelled += drop.id.value
            }

            override fun text(key: String) = texts[key]
        }
    private lateinit var flares: Flares

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        server.addSimpleWorld("world")
        alex = server.addPlayer("Alex")
        alex.addAttachment(MockBukkit.createMockPlugin(), "manna.flare.signal_flare", true)
        flares = Flares(server, host, clock)
        server.pluginManager.registerEvents(flares, MockBukkit.createMockPlugin("Host"))
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    @Test
    fun `a missing bank or missing item never starts a paid drop`() {
        flare = flare.copy(price = 2.5)
        hold()
        flares.use(alex, flare.id)
        created.size shouldBe 0
        alex.inventory.itemInMainHand.amount shouldBe 2
        alex.inventory.clear()
        val bank = io.mockk.mockk<dev.roxandi.manna.api.provider.EconomyProvider>(relaxed = true)
        flares = Flares(server, host, clock, economy = { bank })
        flares.use(alex, flare.id)
        created.size shouldBe 0
        io.mockk.verify(exactly = 0) { bank.withdraw(alex, 2.5) }
    }

    @Test
    @Tag("R-FLR-03")
    fun `failed payment leaves the flare and cooldown untouched and spawn limits skip payment`() {
        val bank = io.mockk.mockk<dev.roxandi.manna.api.provider.EconomyProvider>()
        io.mockk.every { bank.withdraw(alex, 2.5) } returns false andThen true
        flare = flare.copy(price = 2.5)
        flares = Flares(server, host, clock, economy = { bank })
        hold()
        refusal = "limit"
        flares.use(alex, flare.id)
        io.mockk.verify(exactly = 0) { bank.withdraw(alex, 2.5) }
        refusal = null
        flares.use(alex, flare.id)
        created.size shouldBe 0
        alex.inventory.itemInMainHand.amount shouldBe 2
        flares.use(alex, flare.id)
        created.size shouldBe 1
        alex.inventory.itemInMainHand.amount shouldBe 1
        io.mockk.verify(exactly = 2) { bank.withdraw(alex, 2.5) }
    }

    private fun hold(amount: Int = 2) {
        alex.inventory.setItemInMainHand(flares.stack(flare, amount))
    }

    private fun click(player: PlayerMock = alex) {
        server.pluginManager.callEvent(
            PlayerInteractEvent(
                player,
                Action.RIGHT_CLICK_AIR,
                player.inventory.itemInMainHand,
                null,
                BlockFace.SELF,
                EquipmentSlot.HAND,
            ),
        )
    }

    private fun said() = alex.nextComponentMessage()?.let { PlainTextComponentSerializer.plainText().serialize(it) }

    @Test
    @Tag("R-FLR-01")
    fun `a flare is an item of the configured material that carries its id`() {
        val stack = flares.stack(flare, 3)

        stack.type shouldBe Material.FIREWORK_ROCKET
        stack.amount shouldBe 3
        stack.persistentDataContainer.get(Flares.FLARE, PersistentDataType.STRING) shouldBe "signal_flare"
        PlainTextComponentSerializer.plainText().serialize(stack.itemMeta.displayName()!!) shouldBe "Signal flare"
    }

    @Test
    @Tag("R-FLR-03")
    @Tag("R-FLR-04")
    fun `a right click makes the drop of the caller, spends one flare and starts the cooldown`() {
        hold()

        click()

        created shouldBe listOf("flare:Alex")
        used shouldBe listOf("Alex")
        alex.inventory.itemInMainHand.amount shouldBe 1
        clock.advance(1.minutes)
        click()
        said()!! shouldBe "The flare did not work: it recharges for 29m."
        created.size shouldBe 1
        alex.inventory.itemInMainHand.amount shouldBe 1
    }

    @Test
    @Tag("R-FLR-02")
    fun `the cooldown lives in the player and outlives a new flare service`() {
        hold()
        click()
        clock.advance(29.minutes)

        flares = Flares(server, host, clock)
        server.pluginManager.registerEvents(flares, MockBukkit.createMockPlugin("Again"))
        click()

        said()!! shouldBe "The flare did not work: it recharges for 1m."
        clock.advance(2.minutes)
        click()
        created.size shouldBe 2
    }

    @Test
    @Tag("R-FLR-02")
    fun `a refusal tells its reason and keeps the item`() {
        hold(1)
        alex.addAttachment(MockBukkit.createMockPlugin("Other"), "manna.flare.signal_flare", false)
        click()
        said()!! shouldBe "The flare did not work: you may not use it."

        alex.addAttachment(MockBukkit.createMockPlugin("Third"), "manna.flare.signal_flare", true)
        holds = false
        click()
        said()!! shouldBe "The flare did not work: the conditions do not hold here."

        holds = true
        point = null
        click()
        said()!! shouldBe "The flare did not work: no place was found."

        point = DropPoint("world", 1.0, 64.0, 1.0)
        refusal = "the limit of the type is reached"
        click()
        said()!! shouldBe "The flare did not work: the limit of the type is reached."

        alex.inventory.itemInMainHand.amount shouldBe 1
        created.size shouldBe 0
        alex.persistentDataContainer.keys.size shouldBe 0
    }

    @Test
    @Tag("R-FLR-02")
    fun `a flare works only in its worlds and a lang text may phrase the denial`() {
        hold()
        val other = server.addSimpleWorld("nether")
        alex.teleport(other.spawnLocation)
        texts = mapOf("manna.flare_denied" to "<red>No: {reason}")

        click()

        said()!! shouldBe "No: it does not work in this world"
    }

    @Test
    @Tag("R-FLR-01")
    fun `only a right click of the main hand uses a flare and an unknown id is refused`() {
        hold()
        server.pluginManager.callEvent(
            PlayerInteractEvent(
                alex,
                Action.LEFT_CLICK_AIR,
                alex.inventory.itemInMainHand,
                null,
                BlockFace.SELF,
                EquipmentSlot.HAND,
            ),
        )
        server.pluginManager.callEvent(
            PlayerInteractEvent(
                alex,
                Action.RIGHT_CLICK_AIR,
                alex.inventory.itemInMainHand,
                null,
                BlockFace.SELF,
                EquipmentSlot.OFF_HAND,
            ),
        )
        click(alex.also { it.inventory.setItemInMainHand(org.bukkit.inventory.ItemStack(Material.STICK)) })
        created shouldBe emptyList()

        flares.use(alex, "gone")
        said()!! shouldBe "The flare did not work: this flare does not exist any more."
    }

    @Test
    @Tag("R-FLR-01")
    fun `give hands out the flares and what does not fit falls at the feet`() {
        flares.give(alex, flare, 2)
        alex.inventory.contents.count { it != null } shouldBe 1

        repeat(40) { alex.inventory.addItem(org.bukkit.inventory.ItemStack(Material.DIRT, 64)) }
        flares.give(alex, flare, 1)

        server.getWorld("world")!!.entities.size shouldBe 1
        alex.inventory.contents.mapNotNull { it?.type } shouldContain Material.FIREWORK_ROCKET
        flares.onQuit(
            org.bukkit.event.player.PlayerQuitEvent(
                alex,
                net.kyori.adventure.text.Component
                    .empty(),
                org.bukkit.event.player.PlayerQuitEvent.QuitReason.DISCONNECTED,
            ),
        )
    }
}
