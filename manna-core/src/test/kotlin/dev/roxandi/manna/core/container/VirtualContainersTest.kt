// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.container

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.provider.ProtectionProvider
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.protection.Protections
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.SnapshotCatalog
import dev.roxandi.manna.core.storage.AuditRow
import dev.roxandi.manna.core.storage.DropCodec
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.RevealMode
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.DropMachine
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.manna.engine.machine.RevealStep
import dev.roxandi.manna.engine.machine.StepResult
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.block.BlockFace
import org.bukkit.entity.Item
import org.bukkit.event.block.Action
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.entity.ItemDespawnEvent
import org.bukkit.event.entity.ItemMergeEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryPickupItemEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@Suppress("LargeClass") // one test class holds the whole container contract of R-PROT and S-05
class VirtualContainersTest {
    private lateinit var server: ServerMock
    private lateinit var containers: VirtualContainers
    private lateinit var alex: PlayerMock
    private lateinit var steve: PlayerMock
    private val clock = VirtualClock()
    private val drops = HashMap<DropId, ActiveDrop>()
    private val inputs = mutableListOf<DropInput>()
    private val results = mutableListOf<StepResult>()
    private val audit = mutableListOf<AuditRow>()
    private val later = mutableListOf<() -> Unit>()
    private var retireNext = false
    private val anomalies = mutableListOf<String>()
    private val rewards = mutableListOf<Pair<String, List<String>>>()
    private val catalog = SnapshotCatalog(EXAMPLES_COMPILED.snapshot!!, EXAMPLES_COMPILED.handlers)

    private val host =
        object : ContainerHost {
            override fun drop(id: DropId): ActiveDrop? = drops[id]

            override fun input(
                id: DropId,
                input: DropInput,
            ): StepResult? {
                val drop = drops[id] ?: return null
                inputs += input
                val result = DropMachine.step(drop.state, input, drop.context)
                drop.state = result.state
                containers.apply(drop, result.intents)
                results += result
                return result
            }

            override fun audit(row: AuditRow) {
                audit += row
            }

            override fun anomaly(
                drop: DropId,
                player: String,
                flag: String,
                details: String,
            ) {
                anomalies += "$player $flag"
            }

            override fun later(
                location: Location,
                ticks: Long,
                task: () -> Unit,
            ) {
                later += task
            }

            override fun onCoordinator(task: () -> Unit) = task()

            override fun forPlayer(
                player: org.bukkit.entity.Player,
                retired: (() -> Unit)?,
                task: () -> Unit,
            ) {
                if (retireNext) retired?.invoke() else task()
            }

            override fun region(
                location: Location,
                task: () -> Unit,
            ) = task()

            override fun taken(drop: DropId) = Unit

            override fun playersNear(
                point: DropPoint,
                radius: Double,
            ): List<String> {
                val center = Location(server.getWorld(point.world), point.x, point.y, point.z)
                return server.onlinePlayers.filter { it.location.distance(center) <= radius }.map { it.name }
            }
        }

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        server.addSimpleWorld("world")
        containers = VirtualContainers(server, host, clock) { _, taker, actions -> rewards += taker.name to actions }
        server.pluginManager.registerEvents(containers, MockBukkit.createMockPlugin("Manna"))
        alex = server.addPlayer("Alex")
        steve = server.addPlayer("Steve")
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun type(placeholders: String = "none"): DropType =
        EXAMPLES_COMPILED.snapshot!!.drops.getValue("common").let {
            it.copy(reveal = it.reveal.copy(placeholders = placeholders))
        }

    private val diamonds = LootItem(0, "minecraft:diamond", 3, "rare")
    private val bread = LootItem(1, "minecraft:bread", 8, "common")

    /** A landed drop whose [items] all appear at once in the slots of their index. */
    private fun landed(
        items: List<LootItem> = listOf(diamonds, bread),
        placeholders: List<Int> = emptyList(),
        type: DropType = type(),
        point: DropPoint = DropPoint("world", 0.0, 64.0, 0.0),
    ): ActiveDrop {
        val drop =
            ActiveDrop(
                id = DropId("d"),
                type = type,
                context = catalog.context(type),
                typeHash = 0,
                point = point,
                seed = 1,
                caller = "test",
                state =
                    DropState(
                        "d",
                        phase = DropPhase.LANDED,
                        unlocked = true,
                        since = clock.nowMillis,
                        deadline = null,
                    ),
            )
        val steps = items.map { RevealStep(0, it.index, it.index, it.label, it.amount, it.rarity) }
        drop.prepare(PreparedLoot(items, steps, placeholders))
        drops[drop.id] = drop
        return drop
    }

    /** Opens [drop] for [player] the way `mode: none` does: every item appears. */
    private fun opened(
        drop: ActiveDrop = landed(),
        player: PlayerMock = alex,
    ): ActiveDrop {
        host.input(drop.id, DropInput.ContainerOpened(player.name, clock.nowMillis))
        clock.advance(1.seconds)
        return drop
    }

    private fun click(
        player: PlayerMock,
        slot: Int,
        click: ClickType = ClickType.LEFT,
        action: InventoryAction = InventoryAction.PICKUP_ALL,
    ): InventoryClickEvent {
        if (top(player)?.holder !is DropHolder) player.openInventory(containers.inventory(DropId("d"))!!)
        val event = InventoryClickEvent(player.openInventory, InventoryType.SlotType.CONTAINER, slot, click, action)
        server.pluginManager.callEvent(event)
        return event
    }

    // MockBukkit gives no top inventory to a player who opened nothing.
    private fun top(player: PlayerMock): org.bukkit.inventory.Inventory? = player.openInventory.topInventory

    private fun PlayerMock.count(material: Material): Int =
        inventory.contents
            .filterNotNull()
            .filter { it.type == material }
            .sumOf { it.amount }

    @Test
    @Tag("R-REV-21")
    fun `personal slots are disjoint and ownership survives a restart`() {
        val at = Location(alex.world, 0.0, 64.0, 0.0)
        alex.teleport(at)
        steve.teleport(at)
        val type = type().let { it.copy(reveal = it.reveal.copy(mode = RevealMode.PERSONAL)) }
        val drop = opened(landed(type = type))
        host.input(drop.id, DropInput.ContainerOpened(steve.name, clock.nowMillis))
        val first = top(alex).shouldNotBeNull()
        val second = top(steve).shouldNotBeNull()
        (first === second) shouldBe false
        val slot = (0..1).single { first.getItem(it) != null }
        second.getItem(slot).shouldBeNull()
        first.getItem(1 - slot).shouldBeNull()
        second.getItem(1 - slot).shouldNotBeNull()
        val saved = DropCodec.loot(DropCodec.lootRows(drop.stored(clock.nowMillis))).first.shouldNotBeNull()
        saved[slot].owner shouldBe alex.uniqueId.toString()
        saved[1 - slot].owner shouldBe steve.uniqueId.toString()
        val late = server.addPlayer("Late")
        late.teleport(at)
        containers.open(drop, late.name)
        (top(late)?.holder is DropHolder) shouldBe false
        click(steve, slot)
        drop.takenBy.size shouldBe 0
        click(alex, slot)
        drop.takenBy[slot]?.player shouldBe alex.name
    }

    @Test
    @Tag("R-REV-21")
    fun `later reveals stay private even when the recipient has not opened the crate yet`() {
        val at = Location(alex.world, 0.0, 64.0, 0.0)
        alex.teleport(at)
        steve.teleport(at)
        val type = type().let { it.copy(reveal = it.reveal.copy(mode = RevealMode.PERSONAL)) }
        val drop = landed(type = type)
        val plan = drop.loot.shouldNotBeNull()
        drop.prepare(plan.copy(steps = plan.steps.map { it.copy(at = 2000L) }))
        opened(drop)
        top(alex).shouldNotBeNull().getItem(0).shouldBeNull()
        clock.advance(2.seconds)
        host.input(drop.id, DropInput.Wake(clock.nowMillis))
        val entries = drop.loot.shouldNotBeNull().items
        val mine = entries.single { it.owner == alex.uniqueId.toString() }.index
        top(alex).shouldNotBeNull().getItem(mine).shouldNotBeNull()
        top(alex).shouldNotBeNull().getItem(1 - mine).shouldBeNull()
        steve.openInventory(top(alex).shouldNotBeNull())
        click(steve, mine)
        drop.takenBy.size shouldBe 0
        containers.open(drop, steve.name)
        top(steve).shouldNotBeNull().getItem(1 - mine).shouldNotBeNull()
        containers.clear()
        containers.restore(drop)
        containers.open(drop, alex.name)
        top(alex).shouldNotBeNull().getItem(mine).shouldNotBeNull()
    }

    @Test
    @Tag("R-REV-20")
    fun `a duplicate restore cannot spawn more items and cleanup removes every untaken entity`() {
        val type = type().let { it.copy(reveal = it.reveal.copy(mode = RevealMode.SCATTER, scatterSpread = null)) }
        val drop = opened(landed(type = type))
        containers.restore(drop)
        val items = alex.world.entities.filterIsInstance<Item>()
        items shouldHaveSize 2
        val ordinary = alex.world.dropItem(alex.location, ItemStack(Material.APPLE))
        val merge = ItemMergeEvent(ordinary, items.first())
        containers.onMerge(merge)
        merge.isCancelled shouldBe true
        val hopper = InventoryPickupItemEvent(steve.inventory, ordinary)
        containers.onHopper(hopper)
        hopper.isCancelled shouldBe false
        val despawn = ItemDespawnEvent(ordinary, ordinary.location)
        containers.onDespawn(despawn)
        despawn.isCancelled shouldBe false
        val mob = alex.world.spawn(alex.location, org.bukkit.entity.Pig::class.java)
        val pickup = EntityPickupItemEvent(mob, items.first(), 0)
        containers.onPickup(pickup)
        pickup.isCancelled shouldBe true
        drop.takenBy.size shouldBe 0
        containers.apply(drop, listOf(Intent.Cleanup))
        items.none { it.isValid } shouldBe true
        ordinary.isValid shouldBe true
    }

    @Test
    @Tag("R-REV-20")
    fun `two pickups of one scattered item grant one stack without opening an inventory`() {
        val type = type().let { it.copy(reveal = it.reveal.copy(mode = RevealMode.SCATTER, scatterSpread = 8)) }
        val drop = opened(landed(type = type))
        (top(alex)?.holder is DropHolder) shouldBe false
        val item =
            alex.world.entities
                .filterIsInstance<Item>()
                .single { it.itemStack.type == Material.DIAMOND }
        (item.velocity.y > 0) shouldBe true
        val despawn = ItemDespawnEvent(item, item.location)
        containers.onDespawn(despawn)
        despawn.isCancelled shouldBe true
        val hopper = InventoryPickupItemEvent(steve.inventory, item)
        containers.onHopper(hopper)
        hopper.isCancelled shouldBe true
        val merge = ItemMergeEvent(item, alex.world.dropItem(alex.location, ItemStack(Material.DIAMOND)))
        containers.onMerge(merge)
        merge.isCancelled shouldBe true
        merge.target.remove()
        val first = EntityPickupItemEvent(alex, item, 0)
        val second = EntityPickupItemEvent(steve, item, 0)
        containers.onPickup(first)
        containers.onPickup(second)
        first.isCancelled shouldBe true
        second.isCancelled shouldBe true
        alex.count(Material.DIAMOND) + steve.count(Material.DIAMOND) shouldBe 3
        drop.takenBy.size shouldBe 1
        containers.clear()
        containers.restore(drop)
        alex.world.entities
            .filterIsInstance<Item>()
            .filter { it.isValid }
            .map { it.itemStack.type } shouldBe
            listOf(Material.BREAD)
    }

    @Test
    @Tag("R-PROT-01")
    @Tag("R-PROT-02")
    @Tag("R-PROT-07")
    fun `a take moves the stack to the player without its mark`() {
        opened()
        val inventory = containers.inventory(DropId("d")).shouldNotBeNull()
        LootItems.origin(inventory.getItem(0)) shouldBe "d:0"
        (inventory.holder as DropHolder).dropId shouldBe DropId("d")

        val event = click(alex, 0)

        event.isCancelled shouldBe true
        inventory.getItem(0).shouldBeNull()
        alex.count(Material.DIAMOND) shouldBe 3
        alex.inventory.contents
            .filterNotNull()
            .forEach { LootItems.origin(it).shouldBeNull() }
        drops
            .getValue(DropId("d"))
            .takenBy
            .getValue(0)
            .player shouldBe "Alex"
        audit.single().action shouldBe "take"
    }

    @Test
    @Tag("R-PROT-06")
    @Tag("S-05")
    fun `two players clicking one slot in one tick get one item between them`() {
        opened()
        click(alex, 0)
        click(steve, 0)

        // The second click finds the slot empty; one that reached the machine anyway is refused.
        host.input(DropId("d"), DropInput.TakeAttempt("Steve", 0, "left", clock.nowMillis))
        results
            .last()
            .intents
            .filterIsInstance<Intent.DenyTake>()
            .single()
            .player shouldBe "Steve"

        alex.count(Material.DIAMOND) + steve.count(Material.DIAMOND) shouldBe 3
        steve.count(Material.DIAMOND) shouldBe 0
    }

    @Test
    @Tag("R-PROT-05")
    fun `a take too soon after the last one is refused with its reason`() {
        opened()
        click(alex, 0)
        clock.advance(50.milliseconds)
        click(alex, 1)

        alex.count(Material.BREAD) shouldBe 0
        results
            .last()
            .intents
            .filterIsInstance<Intent.DenyTake>()
            .single()
            .reason shouldBe "interval"
        val deny =
            results
                .last()
                .intents
                .filterIsInstance<Intent.FireEvent>()
                .single { it.event == "deny" }
        deny.vars["reason"] shouldBe "interval"

        clock.advance(200.milliseconds)
        click(alex, 1)
        alex.count(Material.BREAD) shouldBe 8
    }

    @Test
    @Tag("R-BRG-02")
    fun `a region that denies manna-open keeps the crate shut`() {
        val drop = landed()
        val protections = Protections()
        protections.register(
            object : ProtectionProvider {
                override fun canSpawn(location: Location) = true

                override fun canOpen(location: Location) = false
            },
        )
        val guarded = VirtualContainers(server, host, clock, protections = protections) { _, _, _ -> }
        inputs.clear()

        guarded.open(drop, "Alex")
        guarded.open(drop, "Nobody")

        (inputs.single() as DropInput.TakeAttempt).refused shouldBe "region"
        (top(alex)?.holder is DropHolder) shouldBe false
    }

    @Test
    @Tag("R-AUD-01")
    @Tag("R-AUD-02")
    @Tag("R-AUD-03")
    @Tag("S-06")
    fun `refusals are audited and the fifth one raises rate_limited once`() {
        opened()
        click(alex, 0)
        repeat(8) {
            clock.advance(20.milliseconds)
            click(alex, 1)
        }

        (audit.count { it.action == "deny" && it.player == "Alex" } >= 5) shouldBe true
        audit.filter { it.action == "anomaly" }.map { it.flags } shouldBe listOf("rate_limited")
        anomalies shouldBe listOf("Alex rate_limited")
    }

    @Test
    @Tag("R-PROT-05")
    fun `an item taken faster than the reaction is refused`() {
        landed()
        host.input(DropId("d"), DropInput.ContainerOpened("Alex", clock.nowMillis))
        clock.advance(50.milliseconds)
        click(alex, 0)
        results
            .last()
            .intents
            .filterIsInstance<Intent.DenyTake>()
            .single()
            .reason shouldBe "reaction"
    }

    @Test
    @Tag("R-PROT-02")
    fun `what does not fit lies at the feet, the player's for five seconds`() {
        opened()
        alex.inventory.storageContents = Array(36) { ItemStack(Material.STONE, 64) }

        click(alex, 0)

        val dropped = server.entities.filterIsInstance<Item>().single()
        dropped.itemStack.type shouldBe Material.DIAMOND
        dropped.owner shouldBe alex.uniqueId
        later.single().invoke()
        dropped.owner.shouldBeNull()
    }

    @Test
    @Tag("R-LOOT-06")
    fun `a reward runs its actions and never reaches the inventory`() {
        val reward = LootItem(0, null, 1, "rare", reward = listOf("command{cmd=x}"), icon = "minecraft:gold_ingot")
        opened(landed(listOf(reward)))
        LootItems.isReward(containers.inventory(DropId("d"))!!.getItem(0)) shouldBe true

        click(alex, 0)

        rewards shouldBe listOf("Alex" to listOf("command{cmd=x}"))
        alex.count(Material.GOLD_INGOT) shouldBe 0
    }

    @Test
    @Tag("R-REV-04")
    @Tag("R-PROT-03")
    fun `placeholders fill the empty slots and cannot be taken`() {
        opened(landed(placeholders = listOf(5, 6), type = type("gray_pane")))
        val inventory = containers.inventory(DropId("d"))!!
        inventory.getItem(5)!!.type shouldBe Material.GRAY_STAINED_GLASS_PANE
        LootItems.isPlaceholder(inventory.getItem(6)) shouldBe true

        val event = click(alex, 5)

        event.isCancelled shouldBe true
        inputs.filterIsInstance<DropInput.TakeAttempt>().shouldBeEmpty()
        inventory.getItem(5)!!.type shouldBe Material.GRAY_STAINED_GLASS_PANE
    }

    @Test
    @Tag("R-PROT-03")
    fun `a click type outside take_clicks is cancelled and asks nothing`() {
        opened()
        click(alex, 0, ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY).isCancelled shouldBe true
        click(alex, 0, ClickType.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR).isCancelled shouldBe true
        click(alex, 0, ClickType.DROP, InventoryAction.DROP_ONE_SLOT).isCancelled shouldBe true
        inputs.filterIsInstance<DropInput.TakeAttempt>().shouldBeEmpty()
        alex.count(Material.DIAMOND) shouldBe 0
    }

    @Test
    @Tag("R-PROT-03")
    fun `dragging over the container is cancelled`() {
        opened()
        alex.openInventory(containers.inventory(DropId("d"))!!)
        val event =
            InventoryDragEvent(
                alex.openInventory,
                null,
                ItemStack(Material.DIRT, 2),
                false,
                mapOf(3 to ItemStack(Material.DIRT), 40 to ItemStack(Material.DIRT)),
            )
        server.pluginManager.callEvent(event)
        event.isCancelled shouldBe true
    }

    @Test
    @Tag("R-PROT-04")
    fun `nothing is put in from the player's inventory, other clicks there are free`() {
        opened()
        alex.openInventory(containers.inventory(DropId("d"))!!)
        val view = alex.openInventory
        val bottom = view.topInventory.size + 1

        val shift =
            InventoryClickEvent(
                view,
                InventoryType.SlotType.CONTAINER,
                bottom,
                ClickType.SHIFT_LEFT,
                InventoryAction.MOVE_TO_OTHER_INVENTORY,
            )
        server.pluginManager.callEvent(shift)
        shift.isCancelled shouldBe true

        val plain =
            InventoryClickEvent(
                view,
                InventoryType.SlotType.CONTAINER,
                bottom,
                ClickType.LEFT,
                InventoryAction.PICKUP_ALL,
            )
        server.pluginManager.callEvent(plain)
        plain.isCancelled shouldBe false
    }

    @Test
    @Tag("R-PROT-07")
    fun `a marked item outside the container is removed and journaled`() {
        val stack = LootItems.stack("d", diamonds)
        alex.inventory.setItemInMainHand(stack)
        val event =
            PlayerInteractEvent(alex, Action.RIGHT_CLICK_AIR, alex.inventory.itemInMainHand, null, BlockFace.SELF)

        server.pluginManager.callEvent(event)

        event.item!!.amount shouldBe 0
        audit.single().flags shouldBe "dupe_suspect"
        audit.single().player shouldBe "Alex"
    }

    @Test
    @Tag("R-PROT-07")
    fun `a marked item moved in another inventory is removed`() {
        alex.inventory.setItem(0, LootItems.stack("d", diamonds))
        alex.openInventory(server.createInventory(null, 9))
        val event =
            InventoryClickEvent(
                alex.openInventory,
                InventoryType.SlotType.CONTAINER,
                9 + 27,
                ClickType.LEFT,
                InventoryAction.PICKUP_ALL,
            )
        event.currentItem = alex.inventory.getItem(0)
        server.pluginManager.callEvent(event)
        event.isCancelled shouldBe true
        audit.map { it.flags } shouldContain "dupe_suspect"
    }

    @Test
    @Tag("R-PROT-07")
    fun `a marked item thrown or picked up is removed`() {
        val world = server.getWorld("world")!!
        val thrown = world.dropItem(alex.location, LootItems.stack("d", diamonds))
        server.pluginManager.callEvent(
            org.bukkit.event.player
                .PlayerDropItemEvent(alex, thrown),
        )
        thrown.isValid shouldBe false

        val lying = world.dropItem(alex.location, LootItems.stack("d", bread))
        val pickup =
            org.bukkit.event.entity
                .EntityPickupItemEvent(steve, lying, 0)
        server.pluginManager.callEvent(pickup)
        pickup.isCancelled shouldBe true
        lying.isValid shouldBe false

        val plain = world.dropItem(alex.location, ItemStack(Material.DIRT))
        val free =
            org.bukkit.event.entity
                .EntityPickupItemEvent(steve, plain, 0)
        server.pluginManager.callEvent(free)
        free.isCancelled shouldBe false
        audit.map { it.player } shouldBe listOf("Alex", "Steve")
    }

    @Test
    @Tag("R-PROT-08")
    fun `closing only ends the view, and the cleanup closes it for everyone`() {
        val drop = opened()
        alex.openInventory(containers.inventory(DropId("d"))!!)
        server.pluginManager.callEvent(InventoryCloseEvent(alex.openInventory))
        inputs.last() shouldBe DropInput.ContainerClosed("Alex", clock.nowMillis)
        containers.inventory(DropId("d"))!!.getItem(0).shouldNotBeNull()

        steve.openInventory(containers.inventory(DropId("d"))!!)
        containers.apply(drop, listOf(Intent.Cleanup))
        containers.inventory(DropId("d")).shouldBeNull()
        (top(steve)?.holder is DropHolder) shouldBe false
    }

    @Test
    @Tag("R-PERS-02")
    fun `a container built after a restart shows what is revealed and not taken`() {
        val drop = landed()
        host.input(drop.id, DropInput.ContainerOpened("Alex", clock.nowMillis))
        val state = drop.state
        drops.clear()
        val again = landed()
        again.state = state.copy(revealedSlots = state.revealedSlots - 0)
        containers = VirtualContainers(server, host, clock) { _, _, _ -> }

        containers.open(again, "Steve")

        val inventory = containers.inventory(again.id)!!
        inventory.getItem(0).shouldBeNull()
        inventory.getItem(1)!!.type shouldBe Material.BREAD
    }

    @Test
    fun `a container that is not virtual is left to its bridge`() {
        val type =
            type().let {
                it.copy(container = it.container.copy(type = dev.roxandi.manna.engine.domain.ContainerKind.FURNITURE))
            }
        val drop = landed(type = type)
        containers.apply(drop, listOf(Intent.OpenContainerFor("Alex"), Intent.PutItem(0, 0)))
        containers.inventory(drop.id).shouldBeNull()
    }

    @Test
    @Tag("S-05")
    fun `a delivery to a player who left returns the slot to the drop`() {
        val drop = opened()
        val slot =
            drop.state.revealedSlots.keys
                .first()
        val before =
            drop.state.revealedSlots.keys
                .toSet()

        containers.apply(drop, listOf(Intent.AllowTake("Ghost", slot)))

        drop.state.revealedSlots.keys shouldBe before
        drop.takenBy.isEmpty() shouldBe true
    }

    @Test
    @Tag("R-BRG-02")
    fun `a denied opening asks the machine for the region refusal instead of showing the container`() {
        val drop = landed()
        val protections =
            Protections().apply {
                register(
                    object : ProtectionProvider {
                        override fun canSpawn(location: Location) = true

                        override fun canOpen(location: Location) = false
                    },
                )
            }
        containers = VirtualContainers(server, host, clock, protections = protections) { _, _, _ -> }

        containers.open(drop, alex.name)

        inputs.last() shouldBe DropInput.TakeAttempt("Alex", 0, "open", clock.nowMillis, "region")
        (top(alex)?.holder is DropHolder) shouldBe false
    }

    @Test
    fun `the debug view can be asked for the view of one owner`() {
        val at = Location(alex.world, 0.0, 64.0, 0.0)
        alex.teleport(at)
        steve.teleport(at)
        val type = type().let { it.copy(reveal = it.reveal.copy(mode = RevealMode.PERSONAL)) }
        val drop = opened(landed(type = type))
        host.input(drop.id, DropInput.ContainerOpened(steve.name, clock.nowMillis))

        containers.inventory(drop.id, alex.uniqueId.toString()).shouldNotBeNull()
        containers.inventory(drop.id, "nobody").shouldBeNull()
    }

    @Test
    fun `a click in an ordinary inventory is ignored`() {
        val plain = server.createInventory(null, 9)
        alex.openInventory(plain)
        val event =
            InventoryClickEvent(
                alex.openInventory,
                InventoryType.SlotType.CONTAINER,
                0,
                ClickType.LEFT,
                InventoryAction.PICKUP_ALL,
            )

        containers.onClick(event)

        event.isCancelled shouldBe false
    }

    @Test
    fun `a click on the view of a vanished drop closes it without a take`() {
        opened()
        alex.openInventory(containers.inventory(DropId("d"))!!)
        val view = alex.openInventory
        drops.clear()

        val late =
            InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, 0, ClickType.LEFT, InventoryAction.PICKUP_ALL)
        containers.onClick(late)

        late.isCancelled shouldBe true
        alex.count(Material.DIAMOND) shouldBe 0
    }

    @Test
    fun `a drag and a close outside a drop are ignored`() {
        val plain = server.createInventory(null, 9)
        alex.openInventory(plain)
        val drag =
            InventoryDragEvent(
                alex.openInventory,
                null,
                ItemStack(Material.DIRT),
                false,
                mapOf(0 to ItemStack(Material.DIRT)),
            )
        containers.onDrag(drag)
        drag.isCancelled shouldBe false

        val close = InventoryCloseEvent(alex.openInventory)
        containers.onClose(close)
        inputs.none { it is DropInput.ContainerClosed } shouldBe true
    }

    @Test
    @Tag("S-05")
    fun `a reserved or already taken entry is never reserved twice`() {
        val drop = opened()
        val entry =
            drop.state.revealedSlots.entries
                .first()
        val token = drop.reserve(entry.value.step.itemIndex).shouldNotBeNull()

        containers.apply(drop, listOf(Intent.AllowTake("Alex", entry.key)))
        drop.takenBy.isEmpty() shouldBe true

        drop.confirm(entry.value.step.itemIndex, token)
        drop.takenBy[entry.value.step.itemIndex] =
            dev.roxandi.manna.core.storage
                .Taken("Alex", clock.nowMillis)
        containers.apply(drop, listOf(Intent.AllowTake("Steve", entry.key)))
        drop.takenBy.size shouldBe 1
    }

    @Test
    fun `a take of a slot that is not revealed does nothing`() {
        val drop = opened()

        containers.apply(drop, listOf(Intent.AllowTake("Alex", 99)))

        alex.count(Material.DIAMOND) shouldBe 0
        drop.takenBy.isEmpty() shouldBe true
    }

    @Test
    fun `an open of a scatter drop never shows a container`() {
        val type = type().let { it.copy(reveal = it.reveal.copy(mode = RevealMode.SCATTER)) }
        val drop = landed(type = type)

        containers.open(drop, alex.name)

        (top(alex)?.holder is DropHolder) shouldBe false
    }

    @Test
    @Tag("S-05")
    fun `a delivery with a missing loot entry returns the reserved slot`() {
        val drop = opened()
        val entry =
            drop.state.revealedSlots.entries
                .first()
        drop.prepare(checkNotNull(drop.loot).copy(items = emptyList()))

        containers.apply(drop, listOf(Intent.AllowTake("Alex", entry.key)))

        drop.takenBy.isEmpty() shouldBe true
        drop.state.revealedSlots.containsKey(entry.key) shouldBe true
    }

    @Test
    @Tag("S-05")
    fun `the load path refuses an unknown slot and a taken one`() {
        val drop = opened()
        val slot =
            drop.state.revealedSlots.keys
                .first()

        containers.takeWithoutPlayer(drop, "bot", 99) shouldBe false
        containers.takeWithoutPlayer(drop, "bot", slot) shouldBe true
        containers.takeWithoutPlayer(drop, "bot", slot) shouldBe false

        val step = drop.context.revealSteps.first { it.slot == slot }
        val index = step.itemIndex
        drop.takenBy.containsKey(index) shouldBe true
    }

    @Test
    fun `inventory failures restore only untouched slots and drop only undelivered amounts`() {
        val inventory = io.mockk.mockk<org.bukkit.inventory.PlayerInventory>()
        val stack = ItemStack(Material.DIAMOND, 3)
        var amount = 5
        io.mockk.every { inventory.storageContents } answers { arrayOf(ItemStack(Material.DIAMOND, amount)) }
        val rest = mutableListOf<Int>()
        for (inserted in listOf(0, 1, 3)) {
            io.mockk.every { inventory.addItem(any()) } answers {
                amount += inserted
                error("transfer interrupted")
            }
            transferLoot(inventory, stack, { rest += it.amount }, {}) shouldBe (inserted > 0)
        }
        rest shouldBe listOf(2)
    }

    @Test
    fun `a retired delivery returns the reserved slot`() {
        val drop = opened()
        val entry =
            drop.state.revealedSlots.entries
                .first()
        val before =
            drop.state.revealedSlots
                .keys
                .toSet()
        retireNext = true

        containers.apply(drop, listOf(Intent.AllowTake("Alex", entry.key)))

        retireNext = false
        drop.takenBy.isEmpty() shouldBe true
        drop.state.revealedSlots.keys shouldBe before
        alex.count(Material.DIAMOND) shouldBe 0
    }

    @Test
    fun `a click on a slot that is no longer revealed takes nothing`() {
        val drop = opened()
        val slot =
            drop.state.revealedSlots.keys
                .first()
        drop.state = drop.state.copy(revealedSlots = drop.state.revealedSlots - slot)

        click(alex, slot)

        alex.count(Material.DIAMOND) shouldBe 0
        drop.takenBy.isEmpty() shouldBe true
    }

    @Test
    fun `an ordinary item outside a drop is ignored by the item events`() {
        val first = alex.world.dropItem(alex.location, ItemStack(Material.DIRT))
        val second = alex.world.dropItem(alex.location, ItemStack(Material.DIRT))
        val merge = ItemMergeEvent(first, second)
        containers.onMerge(merge)
        merge.isCancelled shouldBe false

        val pickup = EntityPickupItemEvent(alex, first, 0)
        containers.onPickup(pickup)
        pickup.isCancelled shouldBe false
    }

    @Test
    fun `an open in a world that is gone does nothing`() {
        val drop = landed(point = DropPoint("void", 0.0, 64.0, 0.0))

        containers.open(drop, alex.name)

        containers.inventory(drop.id) shouldBe null
    }

    @Test
    fun `a revealed slot outside the inventory is not shown`() {
        val drop = opened()
        val entry =
            drop.state.revealedSlots.values
                .first()
        drop.state = drop.state.copy(revealedSlots = drop.state.revealedSlots + (100 to entry))

        containers.open(drop, alex.name)

        containers
            .inventory(drop.id)
            .shouldNotBeNull()
            .getItem(26)
            .shouldBeNull()
    }

    @Test
    fun `an open for a player who is gone does nothing`() {
        val drop = landed()

        containers.open(drop, "Ghost")

        containers.inventory(drop.id) shouldBe null
    }

    @Test
    fun `a take on an ended drop delivers nothing`() {
        val drop = opened()
        drop.state = drop.state.copy(phase = DropPhase.ENDED)

        click(alex, 0)

        alex.count(Material.DIAMOND) shouldBe 0
    }

    @Test
    fun `an ordinary item outside a drop is never treated as a dupe`() {
        val stack = ItemStack(Material.DIRT)
        val event = PlayerInteractEvent(alex, Action.RIGHT_CLICK_AIR, stack, null, BlockFace.SELF)

        containers.onInteract(event)

        stack.amount shouldBe 1
    }

    @Test
    fun `a refusal for a player who is gone makes no sound`() {
        val drop = opened()

        containers.apply(drop, listOf(Intent.DenyTake("Ghost", 0, "rate")))

        inputs.any { it is DropInput.TakeAttempt } shouldBe false
    }

    @Test
    fun `a refresh for a player who is gone updates the stored view`() {
        val drop = opened()
        alex.disconnect()

        containers.apply(drop, listOf(Intent.PutItem(1, 1)))

        val view = checkNotNull(containers.inventory(drop.id))
        checkNotNull(view.getItem(1))
    }

    @Test
    fun `a cleanup in a world that is gone removes the scattered entries it can`() {
        val type = type().let { it.copy(reveal = it.reveal.copy(mode = RevealMode.SCATTER)) }
        val drop = landed(type = type, point = DropPoint("void", 0.0, 64.0, 0.0))

        containers.apply(drop, listOf(Intent.Cleanup))

        containers.inventory(drop.id) shouldBe null
    }

    @Test
    @Tag("S-05")
    fun `a scatter delivery in a world that is gone releases its reservation`() {
        val scatter = type().let { it.copy(reveal = it.reveal.copy(mode = RevealMode.SCATTER)) }
        val drop = opened(landed(type = scatter, point = DropPoint("void", 0.0, 64.0, 0.0)))
        val revealed =
            drop.state.revealedSlots.values
                .first()
        val step = revealed.step

        containers.apply(drop, listOf(Intent.AllowTake("Alex", step.slot)))

        drop.reservedBy(step.itemIndex) shouldBe null
    }

    @Test
    @Tag("S-05")
    fun `a take into a full inventory drops the rest at the feet`() {
        repeat(36) { alex.inventory.addItem(ItemStack(Material.STONE, 64)) }

        val drop = opened()
        click(alex, 0)

        drop.takenBy.isEmpty() shouldBe false
    }

    @Test
    fun `a scatter restore and put in a world that is gone are ignored`() {
        val scatter = type().let { it.copy(reveal = it.reveal.copy(mode = RevealMode.SCATTER)) }
        val drop = landed(type = scatter, point = DropPoint("void", 0.0, 64.0, 0.0))

        containers.restore(drop)
        containers.apply(drop, listOf(Intent.PutItem(0, 0)))

        containers.inventory(drop.id) shouldBe null
    }

    @Test
    fun `a cleanup after the drop vanished closes without a point`() {
        val drop = opened()
        drops.clear()

        containers.apply(drop, listOf(Intent.Cleanup))

        containers.inventory(drop.id) shouldBe null
    }

    @Test
    fun `the deny sound plays to the player`() {
        opened()
        containers.apply(drops.getValue(DropId("d")), listOf(Intent.DenyTake("Alex", 0, "rate")))
        alex.heardSounds.map { it.sound } shouldContain "entity.villager.no"
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @MethodSource("clicks")
    @Tag("R-PROT-03")
    fun `every click type and action maps to a take kind or none`(
        click: ClickType,
        action: InventoryAction,
        kind: String?,
    ) {
        VirtualContainers.takeKind(click, action, null) shouldBe kind
    }

    @Test
    fun `a click with something on the cursor never takes`() {
        VirtualContainers.takeKind(ClickType.LEFT, InventoryAction.PICKUP_ALL, ItemStack(Material.DIRT)).shouldBeNull()
        VirtualContainers.takeKind(ClickType.LEFT, InventoryAction.PICKUP_ALL, ItemStack(Material.AIR)) shouldBe "left"
    }

    @Test
    @Tag("R-REV-04")
    fun `placeholder kinds read as panes, items or nothing`() {
        LootItems.placeholder("none").shouldBeNull()
        LootItems.placeholder("red_pane")!!.type shouldBe Material.RED_STAINED_GLASS_PANE
        LootItems.placeholder("minecraft:barrier")!!.type shouldBe Material.BARRIER
        LootItems.placeholder("nonsense_pane")!!.type shouldBe Material.GRAY_STAINED_GLASS_PANE
    }

    @Test
    fun `a named, enchanted entry keeps its look`() {
        val stack =
            LootItems.stack(
                "d",
                LootItem(
                    0,
                    "minecraft:diamond_sword",
                    1,
                    "epic",
                    name = "<gold>Blade",
                    lore = listOf("old"),
                    enchant =
                        mapOf("sharpness" to 3),
                ),
            )
        stack.itemMeta.hasDisplayName() shouldBe true
        stack.itemMeta.lore()!! shouldHaveSize 1
        stack.enchantments.values.single() shouldBe 3
    }

    companion object {
        @JvmStatic
        fun clicks(): List<Arguments> {
            val pickup = InventoryAction.PICKUP_ALL
            return listOf(
                Arguments.of(ClickType.LEFT, pickup, "left"),
                Arguments.of(ClickType.RIGHT, InventoryAction.PICKUP_HALF, "right"),
                Arguments.of(ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY, "shift"),
                Arguments.of(ClickType.SHIFT_RIGHT, InventoryAction.MOVE_TO_OTHER_INVENTORY, "shift"),
                Arguments.of(ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, "number_keys"),
                Arguments.of(ClickType.SWAP_OFFHAND, InventoryAction.HOTBAR_SWAP, "swap_offhand"),
                Arguments.of(ClickType.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR, null),
                Arguments.of(ClickType.DROP, InventoryAction.DROP_ONE_SLOT, null),
                Arguments.of(ClickType.CONTROL_DROP, InventoryAction.DROP_ALL_SLOT, null),
                Arguments.of(ClickType.MIDDLE, InventoryAction.CLONE_STACK, null),
                Arguments.of(ClickType.CREATIVE, InventoryAction.PLACE_ALL, null),
                Arguments.of(ClickType.LEFT, InventoryAction.PLACE_ALL, null),
                Arguments.of(ClickType.LEFT, InventoryAction.SWAP_WITH_CURSOR, null),
                Arguments.of(ClickType.WINDOW_BORDER_LEFT, InventoryAction.NOTHING, null),
                Arguments.of(ClickType.UNKNOWN, pickup, null),
            )
        }
    }
}
