// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.container

import io.papermc.paper.registry.RegistryAccess
import io.papermc.paper.registry.RegistryKey
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.util.Base64

/**
 * Turns rolled entries into item stacks (vanilla only until the item providers of P3-01) and reads the marks Manna puts
 * on them: `manna:origin = <dropId>:<index>` on every item in a container (R-PROT-07), `manna:reward` on a reward icon
 * (R-LOOT-06) and `manna:placeholder` on a placeholder (R-REV-04).
 */
internal object LootItems {
    val ORIGIN: NamespacedKey = NamespacedKey("manna", "origin")
    val REWARD: NamespacedKey = NamespacedKey("manna", "reward")
    val PLACEHOLDER: NamespacedKey = NamespacedKey("manna", "placeholder")

    private val miniMessage = MiniMessage.miniMessage()
    private val enchantments get() = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT)

    /** The item of a `bytes` entry, or null when it does not decode: `MN-LOOT-002`. */
    fun decode(bytes: String): ItemStack? =
        runCatching { ItemStack.deserializeBytes(Base64.getDecoder().decode(bytes)) }.getOrNull()

    /** The stack of [item] of the drop [dropId], marked with its origin. */
    fun stack(
        dropId: String,
        item: LootItem,
        items: ItemResolver = ItemResolver(),
    ): ItemStack {
        val stack = base(item, items)
        if (item.reward == null) stack.amount = item.amount.coerceIn(1, stack.maxStackSize)
        stack.editMeta { meta ->
            item.name?.let { meta.displayName(text(it)) }
            if (item.lore.isNotEmpty()) meta.lore(item.lore.map(::text))
            item.enchant.forEach { (key, level) ->
                NamespacedKey.fromString(key)?.let(enchantments::get)?.let { meta.addEnchant(it, level, true) }
            }
            meta.persistentDataContainer.set(ORIGIN, PersistentDataType.STRING, "$dropId:${item.index}")
            if (item.reward != null) meta.persistentDataContainer.set(REWARD, PersistentDataType.BOOLEAN, true)
        }
        return stack
    }

    // What the entry is before its name, lore and marks: a reward icon, a stored stack or an item of a provider.
    private fun base(
        item: LootItem,
        items: ItemResolver,
    ): ItemStack =
        when {
            item.reward != null -> item.icon?.let { items.create(it) } ?: ItemStack(Material.PAPER)
            item.bytes != null -> decode(item.bytes) ?: ItemStack(Material.BARRIER)
            else -> item.itemId?.let { items.create(it) } ?: ItemStack(Material.BARRIER)
        }

    /**
     * The placeholder of `placeholders:` (R-REV-04): `none`, a colour pane such as `gray_pane`, or an item id; null
     * for none.
     */
    fun placeholder(kind: String): ItemStack? {
        if (kind == "none" || kind.isBlank()) return null
        val material =
            if (kind.endsWith("_pane") && !kind.contains(':')) {
                Material.matchMaterial(kind.removeSuffix("_pane") + "_stained_glass_pane")
            } else {
                Material.matchMaterial(kind)
            } ?: Material.GRAY_STAINED_GLASS_PANE
        return ItemStack(material).also { stack ->
            stack.editMeta { meta ->
                meta.displayName(Component.empty())
                meta.persistentDataContainer.set(PLACEHOLDER, PersistentDataType.BOOLEAN, true)
            }
        }
    }

    /** The `<dropId>:<index>` of a marked stack, or null. */
    fun origin(stack: ItemStack?): String? =
        stack?.takeUnless { it.isEmpty }?.persistentDataContainer?.get(ORIGIN, PersistentDataType.STRING)

    fun isReward(stack: ItemStack?): Boolean = stack?.persistentDataContainer?.has(REWARD) == true

    fun isPlaceholder(stack: ItemStack?): Boolean = stack?.persistentDataContainer?.has(PLACEHOLDER) == true

    /** A copy of [stack] without the marks, as a player gets it (R-PROT-07). */
    fun released(stack: ItemStack): ItemStack =
        stack.clone().also { copy ->
            copy.editMeta { meta ->
                meta.persistentDataContainer.remove(ORIGIN)
                meta.persistentDataContainer.remove(REWARD)
            }
        }

    private fun text(value: String): Component = miniMessage.deserialize(value)
}
