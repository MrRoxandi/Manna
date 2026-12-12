package dev.roxandi.manna.core.container

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.audit.Anomalies
import dev.roxandi.manna.core.protection.Protections
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.DropText
import dev.roxandi.manna.core.runtime.IntentApplier
import dev.roxandi.manna.core.storage.AuditRow
import dev.roxandi.manna.core.storage.Taken
import dev.roxandi.manna.engine.domain.ContainerKind
import dev.roxandi.manna.engine.limit.AnomalyDetector
import dev.roxandi.manna.engine.limit.AnomalySettings
import dev.roxandi.manna.engine.limit.TakeDecision
import dev.roxandi.manna.engine.limit.TakeLimit
import dev.roxandi.manna.engine.limit.TakeLimiter
import dev.roxandi.manna.engine.machine.DropInput
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.manna.engine.machine.StepResult
import dev.roxandi.quill.core.Clock
import org.bukkit.Location
import org.bukkit.Server
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.PlayerDropItemEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack

/** The inventory of one drop: its own holder, no block (R-PROT-01). */
internal class DropHolder(
    val dropId: DropId,
) : InventoryHolder {
    lateinit var contents: Inventory
        internal set

    override fun getInventory(): Inventory = contents
}

/** What the containers ask of the rest of the runtime. */
internal interface ContainerHost {
    /** The active drop [id], or null. */
    fun drop(id: DropId): ActiveDrop?

    /** Feeds [input] to the machine of [id], as the drop manager does. */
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

    /** Runs [task] after [ticks] ticks, in the region of [location]. */
    fun later(
        location: Location,
        ticks: Long,
        task: () -> Unit,
    )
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
 * The `virtual` containers of the active drops (R-PROT-01…08): a shared inventory per drop, created when someone opens
 * it and filled from the state of the drop, so a restart shows what was revealed and not taken (R-PERS-02). Every click
 * in it is cancelled; an allowed take that passes the limits is moved to the player by the server (R-PROT-02).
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
) : IntentApplier,
    Listener {
    private val holders = HashMap<DropId, DropHolder>()
    private val limiters = HashMap<DropId, TakeLimiter>()
    private val anomalies =
        Anomalies(AnomalyDetector(anomalySettings), host::audit) { drop, player, flag, details ->
            host.anomaly(drop, player, flag, details)
        }

    fun inventory(id: DropId): Inventory? = holders[id]?.contents

    override fun apply(
        drop: ActiveDrop,
        intents: List<Intent>,
    ) {
        if (drop.type.container.type != ContainerKind.VIRTUAL) return
        intents.forEach { intent ->
            when (intent) {
                is Intent.OpenContainerFor -> open(drop, intent.player)
                is Intent.PutItem -> put(drop, intent.slot, intent.lootIndex)
                is Intent.AllowTake -> give(drop, intent.player, intent.slot)
                is Intent.DenyTake -> refuse(intent.player)
                Intent.Cleanup -> close(drop.id)
                else -> Unit
            }
        }
    }

    /** Opens the container of [drop] for [player], as a later click on the crate does (R-OPEN-06). */
    fun open(
        drop: ActiveDrop,
        player: String,
    ) {
        val viewer = server.getPlayerExact(player) ?: return
        val point = drop.point
        val at = Location(server.getWorld(point.world), point.x, point.y, point.z)
        // R-BRG-02: `manna-open` of the region says whether the crate may be opened here.
        if (!protections.canOpen(at)) {
            host.input(drop.id, DropInput.TakeAttempt(player, 0, "open", clock.nowMillis, "region"))
            return
        }
        viewer.openInventory(holder(drop).contents)
    }

    /** Closes every container, as the server stops (ARCHITECTURE 3.3); the loot stays in the database. */
    fun clear() {
        holders.keys.toList().forEach(::close)
    }

    // R-PROT-02…04: nothing moves in the container by itself; an allowed take is carried out by the server.
    @Suppress("ReturnCount") // each guard is one rule of R-PROT-02…04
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
        val drop = host.drop(holder.dropId) ?: return
        val kind = takeKind(event.click, event.action, event.cursor) ?: return
        if (kind !in drop.type.container.takeClicks) return
        val stack = event.currentItem
        if (stack == null || stack.isEmpty || LootItems.isPlaceholder(stack)) return
        take(drop, player, event.slot, kind)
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
        host.input(holder.dropId, DropInput.ContainerClosed(event.player.name, clock.nowMillis))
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
        event.item.remove()
        suspect(origin, event.entity.name, stack)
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

    // R-PROT-05: the limits come first; the machine then says whether the slot still holds the item (R-PROT-06).
    private fun take(
        drop: ActiveDrop,
        player: Player,
        slot: Int,
        kind: String,
    ) {
        val now = clock.nowMillis
        val shown = drop.state.revealedSlots[slot]?.revealedAt ?: now
        val limiter = limiters.getOrPut(drop.id) { TakeLimiter(limit(drop)) }
        val decision = limiter.check(player.name, now, shown)
        val refused = (decision as? TakeDecision.Deny)?.reason?.key
        if (refused != null) {
            host.audit(AuditRow(drop.id.value, player.name, "deny", "slot $slot: $refused", now))
            anomalies.denied(drop.id, player.name, now)
        }
        val result = host.input(drop.id, DropInput.TakeAttempt(player.name, slot, kind, now, refused)) ?: return
        if (result.intents.any { it is Intent.AllowTake && it.player == player.name && it.slot == slot }) {
            limiter.record(player.name, now)
            anomalies.take(drop.id, player.name, now - shown, now)
        }
    }

    // R-PROT-06: the slot is cleared and the entry marked taken before the player gets the item, in one task.
    @Suppress("ReturnCount") // a slot, a mark or a player that is gone ends the take where it is
    private fun give(
        drop: ActiveDrop,
        name: String,
        slot: Int,
    ) {
        val inventory = holders[drop.id]?.contents ?: return
        val stack = inventory.getItem(slot) ?: return
        val origin = LootItems.origin(stack) ?: return
        inventory.setItem(slot, null)
        val index = origin.substringAfter(':').toInt()
        val now = clock.nowMillis
        drop.takenBy[index] = Taken(name, now)
        host.audit(AuditRow(drop.id.value, name, "take", "${stack.type.key} x${stack.amount}", now))
        val player = server.getPlayerExact(name) ?: return
        if (LootItems.isReward(stack)) {
            drop.loot
                ?.items
                ?.getOrNull(index)
                ?.reward
                ?.let { rewards.run(drop, player, it) }
            return
        }
        player.inventory
            .addItem(LootItems.released(stack))
            .values
            .forEach { rest -> dropAtFeet(player, rest) }
    }

    // R-PROT-02: what does not fit lies at the feet, the player's own for five seconds.
    private fun dropAtFeet(
        player: Player,
        stack: ItemStack,
    ) {
        val item = player.world.dropItem(player.location, stack)
        item.owner = player.uniqueId
        host.later(item.location, OWNER_TICKS) { if (item.isValid) item.owner = null }
    }

    private fun refuse(player: String) {
        server.getPlayerExact(player)?.let { it.playSound(it.location, Sound.ENTITY_VILLAGER_NO, 1f, 1f) }
    }

    private fun put(
        drop: ActiveDrop,
        slot: Int,
        lootIndex: Int,
    ) = place(drop, holder(drop).contents, slot, lootIndex)

    private fun place(
        drop: ActiveDrop,
        inventory: Inventory,
        slot: Int,
        lootIndex: Int,
    ) {
        val item = drop.loot?.items?.getOrNull(lootIndex) ?: return
        if (slot in 0 until inventory.size) inventory.setItem(slot, LootItems.stack(drop.id.value, item, items))
    }

    private fun holder(drop: ActiveDrop): DropHolder =
        holders.getOrPut(drop.id) {
            val holder = DropHolder(drop.id)
            val title = DropText.render(drop.type.container.title, drop, clock.nowMillis)
            holder.contents = server.createInventory(holder, drop.type.container.rows * SLOTS_PER_ROW, title)
            fill(drop, holder.contents)
            holder
        }

    // The inventory is built from the state: the placeholders of the plan, then what is revealed and not taken.
    private fun fill(
        drop: ActiveDrop,
        inventory: Inventory,
    ) {
        val placeholder = LootItems.placeholder(drop.type.reveal.placeholders)
        if (placeholder != null) {
            drop.loot?.placeholders?.filter { it in 0 until inventory.size }?.forEach {
                inventory.setItem(
                    it,
                    placeholder,
                )
            }
        }
        drop.state.revealedSlots.forEach { (slot, revealed) -> place(drop, inventory, slot, revealed.step.itemIndex) }
    }

    private fun close(id: DropId) {
        limiters -= id
        anomalies.forget(id)
        val holder = holders.remove(id) ?: return
        holder.contents.viewers
            .toList()
            .forEach { it.closeInventory() }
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
