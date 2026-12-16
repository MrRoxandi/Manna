// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.container

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.audit.Anomalies
import dev.roxandi.manna.core.protection.Protections
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.DropText
import dev.roxandi.manna.core.runtime.IntentApplier
import dev.roxandi.manna.core.runtime.PaperDropEvents
import dev.roxandi.manna.core.storage.AuditRow
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.core.storage.Taken
import dev.roxandi.manna.engine.domain.ContainerKind
import dev.roxandi.manna.engine.domain.RevealMode
import dev.roxandi.manna.engine.limit.AnomalyDetector
import dev.roxandi.manna.engine.limit.AnomalySettings
import dev.roxandi.manna.engine.limit.TakeDecision
import dev.roxandi.manna.engine.limit.TakeLimit
import dev.roxandi.manna.engine.limit.TakeLimiter
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.manna.engine.machine.StepResult
import dev.roxandi.manna.engine.reveal.personalShares
import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.SeededRandom
import net.kyori.adventure.text.Component
import org.bukkit.Location
import org.bukkit.Server
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.entity.ItemDespawnEvent
import org.bukkit.event.entity.ItemMergeEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryPickupItemEvent
import org.bukkit.event.player.PlayerDropItemEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** The inventory of one drop shown to one player: its own holder, no block (R-PROT-01). */
internal class DropHolder(
    val dropId: DropId,
    /** The whole inventory is one player's view; only [owner] sees the personal entries. */
    val player: UUID,
    val owner: String? = null,
) : InventoryHolder {
    lateinit var contents: Inventory
        internal set

    override fun getInventory(): Inventory = contents
}

/** What the containers ask of the rest of the runtime. */
internal interface ContainerHost {
    /** The active drop [id], or null. */
    fun drop(id: DropId): ActiveDrop?

    /** Feeds [input] to the machine of [id]; the caller is already on the coordinator thread. */
    fun input(
        id: DropId,
        input: DropInput,
    ): StepResult?

    fun audit(row: AuditRow)

    /** Raises `anomaly{flag}` of [drop] (R-AUD-03). */
    fun anomaly(
        drop: DropId,
        player: String,
        flag: String,
        details: String,
    )

    /** Runs [task] on the owner thread of the drops (Paper main, Folia global region). */
    fun onCoordinator(task: () -> Unit)

    /** Runs [task] on the thread that owns [player]; [retired] runs when that thread is gone. */
    fun forPlayer(
        player: Player,
        retired: (() -> Unit)? = null,
        task: () -> Unit,
    )

    /** Runs [task] in the region of [location] (a protection or block read). */
    fun region(
        location: Location,
        task: () -> Unit,
    )

    /** Runs [task] after [ticks] ticks, in the region of [location]. */
    fun later(
        location: Location,
        ticks: Long,
        task: () -> Unit,
    )

    /** Persists the state of [drop] after a confirmed take (R-PERS-01). */
    fun taken(drop: DropId)

    /** The names of the players within [radius] of [point], from the last world snapshot. */
    fun playersNear(
        point: DropPoint,
        radius: Double,
    ): List<String>
}

/** Runs the actions of a taken reward (R-LOOT-06); the action host arrives with P1-08. */
internal fun interface RewardRunner {
    fun run(
        drop: ActiveDrop,
        taker: Player,
        actions: List<String>,
    )
}

/**
 * The `virtual` containers of the active drops (R-PROT-01…08). The authoritative slot of a drop stays in its state; a
 * player sees a private view built on their own thread (R-PROT-02, S-05). A click is cancelled synchronously, the
 * coordinator reserves the slot without suspending, the winner receives the item on their thread, and the confirmation
 * is applied once. A stale callback or a second click finds the slot reserved or taken and changes nothing.
 */
@Suppress("TooManyFunctions") // one handler per intent and per inventory event
internal class VirtualContainers(
    private val server: Server,
    private val host: ContainerHost,
    private val clock: Clock,
    anomalySettings: AnomalySettings = AnomalySettings(),
    private val protections: Protections = Protections(),
    private val items: ItemResolver = ItemResolver(),
    private val rewards: RewardRunner,
    private val events: PaperDropEvents? = null,
) : IntentApplier,
    Listener {
    private val views = ConcurrentHashMap<DropId, ConcurrentHashMap<UUID, DropHolder>>()
    private val scattered = ScatteredItems(server, items)
    private val limiters = HashMap<DropId, TakeLimiter>()
    private val anomalies =
        Anomalies(AnomalyDetector(anomalySettings), host::audit) { drop, player, flag, details ->
            host.anomaly(drop, player, flag, details)
        }

    /** The view of [id] that is already open; a bridge container and a cleaned-up drop have none. */
    @Suppress("ReturnCount")
    fun inventory(
        id: DropId,
        owner: String? = null,
    ): Inventory? {
        val existing = views[id] ?: return null
        if (owner != null) return existing.values.firstOrNull { it.owner == owner }?.contents
        return existing.values.firstOrNull()?.contents
    }

    fun restore(drop: ActiveDrop) {
        if (drop.type.reveal.mode == RevealMode.SCATTER) {
            val point = drop.point
            val at = server.getWorld(point.world)?.let { Location(it, point.x, point.y, point.z) }
            if (at == null) return
            host.region(at) {
                drop.state.revealedSlots.forEach { (slot, entry) -> scattered.put(drop, slot, entry.step.itemIndex) }
            }
        }
    }

    override fun apply(
        drop: ActiveDrop,
        intents: List<Intent>,
    ) {
        if (drop.type.container.type != ContainerKind.VIRTUAL && drop.type.reveal.mode !in SPECIAL_MODES) return
        val personal = drop.type.reveal.mode == RevealMode.PERSONAL
        if (personal && intents.any { it is Intent.FireEvent && it.event == "opened" }) {
            assign(drop)
        }
        var changed = false
        intents.forEach { intent ->
            when (intent) {
                is Intent.OpenContainerFor -> {
                    open(drop, intent.player)
                }

                is Intent.PutItem -> {
                    put(drop, intent.slot, intent.lootIndex)
                    changed = true
                }

                is Intent.AllowTake -> {
                    reserveAndDeliver(drop, intent.player, intent.slot)
                    changed = true
                }

                is Intent.DenyTake -> {
                    refuse(intent.player)
                }

                Intent.Cleanup -> {
                    close(drop.id)
                }

                else -> {}
            }
        }
        if (changed) refresh(drop)
    }

    private fun assign(drop: ActiveDrop) {
        val loot = drop.loot ?: return
        val players =
            host
                .playersNear(
                    drop.point,
                    drop.type.reveal.nearRadius
                        .toDouble(),
                ).mapNotNull { server.getPlayerExact(it)?.uniqueId?.toString() }
        assignPersonal(drop, loot, players)
    }

    fun assignPersonal(
        drop: ActiveDrop,
        loot: PreparedLoot,
        players: List<String>,
    ) {
        val owners = personalShares(loot.items.size, players, SeededRandom(drop.seed))
        drop.prepare(loot.copy(items = loot.items.mapIndexed { i, item -> item.copy(owner = owners.getOrNull(i)) }))
    }

    /** Opens the container of [drop] for [player], as a later click on the crate does (R-OPEN-06). */
    @Suppress("ReturnCount")
    fun open(
        drop: ActiveDrop,
        player: String,
    ) {
        val viewer = server.getPlayerExact(player) ?: return
        val mode = drop.type.reveal.mode
        if (mode == RevealMode.SCATTER) return
        val owner = viewer.uniqueId.toString().takeIf { mode == RevealMode.PERSONAL }
        if (owner != null && drop.loot?.items?.none { it.owner == owner } == true) return
        val point = drop.point
        val at = server.getWorld(point.world)?.let { Location(it, point.x, point.y, point.z) } ?: return
        // R-BRG-02: `manna-open` of the region says whether the crate may be opened here; the read is a region read.
        host.region(at) {
            if (protections.canOpen(at)) {
                show(drop, viewer, owner)
            } else {
                host.onCoordinator {
                    host.input(drop.id, DropInput.TakeAttempt(player, 0, "open", clock.nowMillis, "region"))
                }
            }
        }
    }

    private fun show(
        drop: ActiveDrop,
        viewer: Player,
        owner: String?,
    ) {
        val snapshot = snapshot(drop, owner)
        val title = DropText.render(drop.type.container.title, drop, clock.nowMillis)
        host.forPlayer(viewer) {
            val holder = holder(drop, viewer.uniqueId, owner, snapshot, title)
            fill(holder, snapshot)
            viewer.openInventory(holder.contents)
        }
    }

    /** Closes every container, as the server stops (ARCHITECTURE 3.3); the loot stays in the database. */
    fun clear() {
        views.keys.toList().forEach(::close)
        scattered.clear()
    }

    // R-PROT-02…04: nothing moves in the container by itself; an allowed take is carried out by the server.
    @Suppress("ReturnCount", "CyclomaticComplexMethod") // each guard is one rule of R-PROT-02…04
    @EventHandler(priority = EventPriority.LOWEST)
    fun onClick(event: InventoryClickEvent) {
        val holder = event.view.topInventory.holder as? DropHolder
        if (holder == null) {
            dupeCheck(event)
            return
        }
        val inContainer = event.clickedInventory === holder.contents
        if (!inContainer) {
            // R-PROT-04: a click in the player's inventory may not move anything into the container.
            if (event.action in INTO_CONTAINER) event.isCancelled = true
            return
        }
        event.isCancelled = true
        val player = event.whoClicked as? Player ?: return
        if (holder.player != player.uniqueId) return
        if (holder.owner != null && holder.owner != player.uniqueId.toString()) return
        val drop = host.drop(holder.dropId)
        if (drop == null) {
            host.onCoordinator { close(holder.dropId) }
            return
        }
        val kind = takeKind(event.click, event.action, event.cursor) ?: return
        if (kind !in drop.type.container.takeClicks) return
        val slot = event.slot
        val shown = drop.state.revealedSlots[slot] ?: return
        if (LootItems.isPlaceholder(event.currentItem) || event.currentItem?.isEmpty != false) return
        host.onCoordinator { take(drop, player.uniqueId, player.name, slot, shown.step.itemIndex, kind) }
    }

    // R-PROT-03: dragging never touches the container.
    @EventHandler(priority = EventPriority.LOWEST)
    fun onDrag(event: InventoryDragEvent) {
        val holder = event.view.topInventory.holder as? DropHolder ?: return
        if (event.rawSlots.any { it < holder.contents.size }) event.isCancelled = true
    }

    // R-PROT-08: closing is only the end of a view.
    @EventHandler
    fun onClose(event: InventoryCloseEvent) {
        val holder = event.inventory.holder as? DropHolder ?: return
        if ((event.view.topInventory.holder as? DropHolder) !== holder) return
        host.onCoordinator {
            host.input(holder.dropId, DropInput.ContainerClosed(event.player.name, clock.nowMillis))
        }
    }

    // R-PROT-07: a marked item outside its container is a dupe attempt; it is removed and journaled.
    @EventHandler(priority = EventPriority.LOWEST)
    fun onInteract(event: PlayerInteractEvent) {
        val stack = event.item ?: return
        val origin = LootItems.origin(stack) ?: return
        event.isCancelled = true
        stack.amount = 0
        suspect(origin, event.player.name, stack)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onDropItem(event: PlayerDropItemEvent) {
        val stack = event.itemDrop.itemStack
        val origin = LootItems.origin(stack) ?: return
        event.itemDrop.remove()
        suspect(origin, event.player.name, stack)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onPickup(event: EntityPickupItemEvent) {
        val stack = event.item.itemStack
        val origin = LootItems.origin(stack) ?: return
        event.isCancelled = true
        val target = scattered[event.item]
        if (target != null) {
            val player = event.entity as? Player
            val drop = target.drop
            if (player != null) {
                host.onCoordinator {
                    val live = host.drop(drop) ?: return@onCoordinator
                    take(live, player.uniqueId, player.name, target.slot, target.index, "pickup")
                }
            }
        } else {
            event.item.remove()
            suspect(origin, event.entity.name, stack)
        }
    }

    @EventHandler
    fun onDespawn(event: ItemDespawnEvent) {
        if (scattered[event.entity] != null) event.isCancelled = true
    }

    @EventHandler
    fun onHopper(event: InventoryPickupItemEvent) {
        if (scattered[event.item] != null) event.isCancelled = true
    }

    @EventHandler
    fun onMerge(event: ItemMergeEvent) {
        if (scattered[event.entity] != null || scattered[event.target] != null) event.isCancelled = true
    }

    private fun dupeCheck(event: InventoryClickEvent) {
        listOfNotNull(event.currentItem, event.cursor).forEach { stack ->
            val origin = LootItems.origin(stack) ?: return@forEach
            event.isCancelled = true
            stack.amount = 0
            suspect(origin, event.whoClicked.name, stack)
        }
    }

    private fun suspect(
        origin: String,
        player: String,
        stack: ItemStack,
    ) {
        val dropId = origin.substringBefore(':')
        host.audit(AuditRow(dropId, player, "dupe", "${stack.type.key} from $origin", clock.nowMillis, DUPE_SUSPECT))
    }

    // R-PROT-05, R-PROT-06: limits and reservation happen on the coordinator, without a suspension between the check
    // and the reservation, so exactly one request wins a slot.
    @Suppress("ReturnCount")
    private fun take(
        drop: ActiveDrop,
        player: UUID,
        name: String,
        slot: Int,
        index: Int,
        kind: String,
    ) {
        if (drop.state.isEnded) return
        val current = drop.state.revealedSlots[slot] ?: return
        if (current.step.itemIndex != index) return
        if (index in drop.takenBy || drop.reservedBy(index) != null) return
        val owner = drop.ownerOf(index)
        if (drop.type.reveal.mode == RevealMode.PERSONAL && owner != player.toString()) return
        val now = clock.nowMillis
        val shown = current.revealedAt
        val limiter = limiters.getOrPut(drop.id) { TakeLimiter(limit(drop)) }
        val decision = limiter.check(name, now, shown)
        val refused = (decision as? TakeDecision.Deny)?.reason?.key
        if (refused != null) {
            host.audit(AuditRow(drop.id.value, name, "deny", "slot $slot: $refused", now))
            anomalies.denied(drop.id, name, now)
        } else if (!allowedByAddon(drop, player, name, slot, index)) {
            return
        }
        val result =
            host.input(
                drop.id,
                DropInput.TakeAttempt(name, slot, kind, now, refused),
            ) ?: return
        if (result.intents.any { it is Intent.AllowTake && it.player == name && it.slot == slot }) {
            limiter.record(name, now)
            anomalies.take(drop.id, name, now - shown, now)
        }
    }

    private fun allowedByAddon(
        drop: ActiveDrop,
        player: UUID,
        name: String,
        slot: Int,
        index: Int,
    ): Boolean {
        val dispatcher = events ?: return true
        val viewer = server.getPlayerExact(name)?.takeIf { it.uniqueId == player }
        val item = drop.loot?.items?.getOrNull(index)
        return when {
            viewer == null || item == null -> {
                false
            }

            !dispatcher.takeAllowed(drop, viewer, slot, item) -> {
                refuse(name)
                false
            }

            else -> {
                host.drop(drop.id) === drop && !drop.state.isEnded &&
                    drop.state.revealedSlots[slot]
                        ?.step
                        ?.itemIndex == index &&
                    index !in drop.takenBy && drop.reservedBy(index) == null
            }
        }
    }

    // The machine allowed the take and already removed the slot; the plan still knows which entry it held.
    @Suppress("ReturnCount")
    private fun reserveAndDeliver(
        drop: ActiveDrop,
        name: String,
        slot: Int,
    ) {
        val step = drop.context.revealSteps.firstOrNull { it.slot == slot } ?: return
        val index = step.itemIndex
        val viewer = server.getPlayerExact(name)
        if (viewer == null) {
            drop.restoreSlot(step, clock.nowMillis, name)
            host.taken(drop.id)
            refresh(drop)
            return
        }
        val token = drop.reserve(index) ?: return
        val item = drop.loot?.items?.getOrNull(index)
        if (item == null) {
            drop.release(index, token)
            drop.restoreSlot(step, clock.nowMillis, name)
            host.taken(drop.id)
            refresh(drop)
            return
        }
        val stack = LootItems.stack(drop.id.value, item, items)
        val point = drop.point
        if (drop.type.reveal.mode == RevealMode.SCATTER) {
            val at = server.getWorld(point.world)?.let { Location(it, point.x, point.y, point.z) }
            if (at == null) {
                drop.release(index, token)
                return
            }
            host.region(at) {
                scattered.remove(drop.id, slot)?.remove()
                host.onCoordinator { deliver(drop, viewer, name, slot, index, token, item, stack) }
            }
            return
        }
        deliver(drop, viewer, name, slot, index, token, item, stack)
    }

    /**
     * The load test takes a slot without a client: the reservation and the confirmation are the real ones, only the
     * inventory transfer is skipped because there is no player to receive it.
     */
    @Suppress("ReturnCount")
    fun takeWithoutPlayer(
        drop: ActiveDrop,
        name: String,
        slot: Int,
    ): Boolean {
        val step = drop.context.revealSteps.firstOrNull { it.slot == slot } ?: return false
        val index = step.itemIndex
        val token = drop.reserve(index) ?: return false
        confirm(drop, index, token, name, delivered = true)
        return true
    }

    @Suppress("TooGenericExceptionCaught") // an inventory may throw a runtime failure after it changed
    private fun deliver(
        drop: ActiveDrop,
        viewer: Player,
        name: String,
        slot: Int,
        index: Int,
        token: String,
        item: LootItem,
        stack: ItemStack,
    ) {
        val recipient = viewer.uniqueId
        host.forPlayer(
            viewer,
            retired = { host.onCoordinator { confirm(drop, index, token, name, delivered = false) } },
        ) {
            views[drop.id]?.get(viewer.uniqueId)?.contents?.setItem(slot, null)
            if (item.reward != null) {
                rewards.run(drop, viewer, item.reward)
                host.onCoordinator { confirm(drop, index, token, name, delivered = true, player = recipient) }
                return@forPlayer
            }
            val delivered =
                transferLoot(viewer.inventory, LootItems.released(stack), { dropAtFeet(viewer, it) }) { failure ->
                    val message = "${stack.type.key} x${stack.amount}: ${failure.message}"
                    host.onCoordinator {
                        host.audit(AuditRow(drop.id.value, name, "delivery_error", message, clock.nowMillis))
                    }
                }
            host.onCoordinator { confirm(drop, index, token, name, delivered, recipient) }
        }
    }

    // The one confirmation of a reservation: a second or stale one finds no reservation and changes nothing.
    private fun confirm(
        drop: ActiveDrop,
        index: Int,
        token: String,
        name: String,
        delivered: Boolean,
        player: UUID? = null,
    ) {
        if (!drop.confirm(index, token)) return
        if (!delivered) {
            drop.context.revealSteps.firstOrNull { it.itemIndex == index }?.let { step ->
                drop.restoreSlot(step, clock.nowMillis, name)
                host.taken(drop.id)
            }
            refresh(drop)
            return
        }
        val now = clock.nowMillis
        drop.takenBy[index] = Taken(name, now)
        val item = drop.loot?.items?.getOrNull(index)
        host.audit(
            AuditRow(
                drop.id.value,
                name,
                "take",
                "${item?.label ?: "reward"} x${item?.amount ?: 1}",
                now,
            ),
        )
        host.taken(drop.id)
        refresh(drop)
        if (item != null && player != null) {
            val step = drop.context.revealSteps.firstOrNull { it.itemIndex == index }
            if (step != null) events?.taken(drop, player, name, step.slot, item)
        }
    }

    private fun dropAtFeet(
        player: Player,
        stack: ItemStack,
    ) {
        val item = player.world.dropItem(player.location, stack)
        item.owner = player.uniqueId
        host.later(item.location, OWNER_TICKS) { if (item.isValid) item.owner = null }
    }

    private fun refuse(player: String) {
        server.getPlayerExact(player)?.let { viewer ->
            host.forPlayer(viewer) {
                viewer.playSound(viewer.location, Sound.ENTITY_VILLAGER_NO, 1f, 1f)
            }
        }
    }

    private fun put(
        drop: ActiveDrop,
        slot: Int,
        lootIndex: Int,
    ) {
        if (drop.type.reveal.mode == RevealMode.SCATTER) {
            val point = drop.point
            server.getWorld(point.world)?.let { Location(it, point.x, point.y, point.z) }?.let { at ->
                host.region(at) { scattered.put(drop, slot, lootIndex) }
            }
        }
    }

    // The view of a player is a projection of the state: shared entries for everyone, personal entries for the owner.
    private fun snapshot(
        drop: ActiveDrop,
        owner: String?,
    ): List<Pair<Int, ItemStack?>> {
        val inventorySize = drop.type.container.rows * SLOTS_PER_ROW
        val slots = HashMap<Int, ItemStack?>()
        drop.loot
            ?.placeholders
            ?.filter { it in 0 until inventorySize }
            ?.forEach { slots[it] = LootItems.placeholder(drop.type.reveal.placeholders) }
        drop.state.revealedSlots.forEach { (slot, revealed) ->
            val index = revealed.step.itemIndex
            if (slot !in 0 until inventorySize) return@forEach
            if (owner != null && drop.ownerOf(index) != owner) return@forEach
            if (index in drop.takenBy || drop.reservedBy(index) != null) return@forEach
            val item = drop.loot?.items?.getOrNull(index) ?: return@forEach
            slots[slot] = LootItems.stack(drop.id.value, item, items)
        }
        return slots.entries.map { it.key to it.value }
    }

    private fun refresh(drop: ActiveDrop) {
        val holder = views[drop.id] ?: return
        holder.forEach { (uuid, view) ->
            val snapshot = snapshot(drop, view.owner)
            val player = server.getPlayer(uuid)
            if (player == null) {
                fill(view, snapshot)
            } else {
                host.forPlayer(player) { fill(view, snapshot) }
            }
        }
    }

    private fun fill(
        holder: DropHolder,
        snapshot: List<Pair<Int, ItemStack?>>,
    ) {
        val inventory = holder.contents
        for (slot in 0 until inventory.size) inventory.setItem(slot, null)
        snapshot.forEach { (slot, stack) -> if (slot in 0 until inventory.size) inventory.setItem(slot, stack) }
    }

    private fun holder(
        drop: ActiveDrop,
        player: UUID,
        owner: String?,
        snapshot: List<Pair<Int, ItemStack?>> = snapshot(drop, owner),
        title: Component = DropText.render(drop.type.container.title, drop, clock.nowMillis),
    ): DropHolder =
        views.getOrPut(drop.id) { ConcurrentHashMap() }.getOrPut(player) {
            val holder = DropHolder(drop.id, player, owner)
            holder.contents = server.createInventory(holder, drop.type.container.rows * SLOTS_PER_ROW, title)
            fill(holder, snapshot)
            holder
        }

    private fun ActiveDrop.ownerOf(index: Int) = loot?.items?.getOrNull(index)?.owner

    private fun close(id: DropId) {
        limiters -= id
        anomalies.forget(id)
        scattered.close(id)
        views.remove(id)?.forEach { (_, holder) ->
            holder.contents.viewers
                .filterIsInstance<Player>()
                .toList()
                .forEach { viewer -> host.forPlayer(viewer) { viewer.closeInventory() } }
        }
        val drop = host.drop(id)
        val point = drop?.point
        val at = point?.let { server.getWorld(it.world)?.let { world -> Location(world, it.x, it.y, it.z) } }
        if (at != null) host.region(at) { scattered.close(id) } else scattered.close(id)
    }

    private fun limit(drop: ActiveDrop): TakeLimit {
        val config = drop.type.container.takeLimit
        return TakeLimit(
            perSecond = config.perSecond,
            minInterval = config.minInterval.toMillis(),
            perPlayer = config.perPlayer,
            minReaction = config.minReaction.toMillis(),
        )
    }

    companion object {
        private const val SLOTS_PER_ROW = 9
        private const val OWNER_TICKS = 100L
        private const val DUPE_SUSPECT = "dupe_suspect"

        private val SPECIAL_MODES = setOf(RevealMode.SCATTER, RevealMode.PERSONAL)
        private val INTO_CONTAINER = setOf(InventoryAction.MOVE_TO_OTHER_INVENTORY, InventoryAction.COLLECT_TO_CURSOR)

        private val TAKE_ACTIONS =
            setOf(
                InventoryAction.PICKUP_ALL,
                InventoryAction.PICKUP_HALF,
                InventoryAction.PICKUP_SOME,
                InventoryAction.PICKUP_ONE,
                InventoryAction.MOVE_TO_OTHER_INVENTORY,
                InventoryAction.HOTBAR_SWAP,
            )

        /**
         * The `take_clicks` name of a click that may take (R-PROT-03), or null for one that never does: drag, double
         * click, drop, a click with something on the cursor, and the rest.
         */
        fun takeKind(
            click: ClickType,
            action: InventoryAction,
            cursor: ItemStack?,
        ): String? {
            if (action !in TAKE_ACTIONS || (cursor != null && !cursor.isEmpty)) return null
            return when (click) {
                ClickType.LEFT -> "left"
                ClickType.RIGHT -> "right"
                ClickType.SHIFT_LEFT, ClickType.SHIFT_RIGHT -> "shift"
                ClickType.NUMBER_KEY -> "number_keys"
                ClickType.SWAP_OFFHAND -> "swap_offhand"
                else -> null
            }
        }
    }
}
