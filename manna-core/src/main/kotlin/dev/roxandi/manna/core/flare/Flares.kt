// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.flare

import dev.roxandi.manna.api.provider.EconomyProvider
import dev.roxandi.manna.core.container.ItemResolver
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.CreateResult
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.engine.domain.FlareDef
import dev.roxandi.quill.core.Clock
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Server
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration.Companion.milliseconds

/** What the flares ask of the rest of the runtime. */
internal interface FlareHost {
    val flares: Map<String, FlareDef>

    /** The conditions of the flare at the point of the player (R-FLR-02). */
    fun holds(
        flare: FlareDef,
        point: DropPoint,
        caller: String,
    ): Boolean

    /** The point of the provider of the flare, from the position of the player (R-LOC-06). */
    fun pick(
        flare: FlareDef,
        caller: String,
        from: DropPoint,
    ): CompletableFuture<DropPoint?>

    fun create(
        flare: FlareDef,
        point: DropPoint,
        caller: String,
        pay: () -> Boolean,
    ): CreateResult

    /** `flare_used` of the flare, fired on the drop that it made. */
    fun used(
        flare: FlareDef,
        drop: ActiveDrop,
        player: String,
    )

    /** Runs [task] on the main thread; a chunk answers anywhere. */
    fun onMain(task: () -> Unit)

    /** Runs [task] on the thread of [player]; the inventory and the PDC of the flare belong there. */
    fun forPlayer(
        player: Player,
        task: () -> Unit,
    )

    /** Ends [drop], whose flare could not be spent after all (R-FLR-03). */
    fun cancel(drop: ActiveDrop)

    /** The text of a lang key, or null. */
    fun text(key: String): String?
}

/**
 * The flares of DSL section 17 (R-FLR-01…04): an item that carries `manna:flare = <id>`, used by a right click. The
 * checks run in the order of R-FLR-02; a refusal tells its reason and leaves the item, and the item is spent and the
 * cooldown starts only after the drop was made (R-FLR-03). The cooldown is a number in the PDC of the player, so it
 * outlives a rejoin and a restart.
 */
@Suppress("TooManyFunctions") // the checks of R-FLR-02 are one small function each
internal class Flares(
    private val server: Server,
    private val host: FlareHost,
    private val clock: Clock,
    private val items: ItemResolver = ItemResolver(),
    private val economy: () -> EconomyProvider? = { null },
) : Listener {
    private val pending = HashSet<String>()
    private val miniMessage = MiniMessage.miniMessage()

    /** Gives [amount] flares of [flare] to [player]; what does not fit falls at their feet. */
    fun give(
        player: Player,
        flare: FlareDef,
        amount: Int,
    ) {
        val left = player.inventory.addItem(stack(flare, amount.coerceAtLeast(1)))
        left.values.forEach { player.world.dropItemNaturally(player.location, it) }
    }

    fun stack(
        flare: FlareDef,
        amount: Int,
    ): ItemStack {
        val stack = items.create(flare.item.toString(), amount) ?: ItemStack(Material.FIREWORK_ROCKET, amount)
        stack.editMeta { meta ->
            flare.name?.let { meta.displayName(text(it)) }
            if (flare.lore.isNotEmpty()) meta.lore(flare.lore.map(::text))
            meta.persistentDataContainer.set(FLARE, PersistentDataType.STRING, flare.id)
        }
        return stack
    }

    @EventHandler
    fun onUse(event: PlayerInteractEvent) {
        val id = event.item?.persistentDataContainer?.get(FLARE, PersistentDataType.STRING) ?: return
        if (event.hand != EquipmentSlot.HAND || !event.action.isRightClick) return
        event.isCancelled = true
        use(event.player, id)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        val name = event.player.name
        host.onMain { pending.remove(name) }
    }

    /** One use of the flare [id] by [player]: the checks of R-FLR-02 in order. */
    @Suppress("CyclomaticComplexMethod") // the checks of R-FLR-02 are one small branch each
    fun use(
        player: Player,
        id: String,
    ) {
        val flare = host.flares[id]
        val early =
            when {
                flare == null -> "this flare does not exist any more"
                !player.hasPermission("manna.flare.$id") -> "you may not use it"
                left(player, id) > 0 -> "it recharges for ${left(player, id).milliseconds}"
                slot(player, id) < 0 -> "the flare is no longer available"
                flare.worlds != null && player.world.name !in flare.worlds!! -> "it does not work in this world"
                else -> null
            }
        if (early != null || flare == null) return deny(player, early.orEmpty())
        val here = player.location
        val from = DropPoint(here.world.name, here.x, here.y, here.z)
        val caller = "flare:${player.name}"
        host.onMain {
            if (player.name in pending) return@onMain deny(player, "the last one is still on its way")
            if (!host.holds(flare, from, caller)) return@onMain deny(player, "the conditions do not hold here")
            pending += player.name
            host.pick(flare, caller, from).whenComplete { point, failure ->
                host.onMain {
                    pending -= player.name
                    when {
                        failure != null || point == null -> deny(player, "no place was found")
                        else -> finish(player, flare, point, caller)
                    }
                }
            }
        }
    }

    private fun finish(
        player: Player,
        flare: FlareDef,
        point: DropPoint,
        caller: String,
    ) {
        val result =
            host.create(flare, point, caller) {
                flare.price == 0.0 || economy()?.withdraw(player, flare.price) == true
            }
        when (result) {
            is CreateResult.Refused -> {
                deny(player, result.reason)
            }

            is CreateResult.Created -> {
                host.forPlayer(player) {
                    if (!player.isOnline || slot(player, flare.id) < 0) {
                        host.onMain { host.cancel(result.drop) }
                        deny(player, "the flare is no longer available")
                        return@forPlayer
                    }
                    spend(player, flare.id)
                    player.persistentDataContainer.set(
                        cooldown(flare.id),
                        PersistentDataType.LONG,
                        clock.nowMillis + flare.cooldown.millis,
                    )
                    host.onMain { host.used(flare, result.drop, player.name) }
                }
            }
        }
    }

    // R-FLR-03: one piece of the flare in the main hand, or the first one of the inventory that still carries it.
    private fun slot(
        player: Player,
        id: String,
    ): Int {
        val inventory = player.inventory
        return if (carries(inventory.itemInMainHand, id)) {
            inventory.heldItemSlot
        } else {
            inventory.contents.indexOfFirst { carries(it, id) }
        }
    }

    private fun spend(
        player: Player,
        id: String,
    ) {
        val inventory = player.inventory
        val slot = slot(player, id)
        if (slot < 0) return
        val stack = checkNotNull(inventory.getItem(slot))
        inventory.setItem(slot, if (stack.amount <= 1) null else stack.clone().also { it.amount -= 1 })
    }

    private fun carries(
        stack: ItemStack?,
        id: String,
    ) = stack?.persistentDataContainer?.get(FLARE, PersistentDataType.STRING) == id

    private fun left(
        player: Player,
        id: String,
    ): Long =
        ((player.persistentDataContainer.get(cooldown(id), PersistentDataType.LONG) ?: 0L) - clock.nowMillis)
            .coerceAtLeast(0)

    // `flare_denied`: the text of `manna.flare_denied` with the reason, in the language of the server.
    private fun deny(
        player: Player,
        reason: String,
    ) {
        val template = host.text("manna.flare_denied") ?: "<red>The flare did not work: {reason}."
        host.forPlayer(player) { player.sendMessage(text(template.replace("{reason}", reason))) }
    }

    private fun text(value: String): Component = miniMessage.deserialize(value)

    private fun cooldown(id: String) =
        NamespacedKey(
            "manna",
            "flare_cd_" + id.lowercase().replace(Regex("[^a-z0-9_.-]"), "_"),
        )

    companion object {
        val FLARE: NamespacedKey = NamespacedKey("manna", "flare")
    }
}
