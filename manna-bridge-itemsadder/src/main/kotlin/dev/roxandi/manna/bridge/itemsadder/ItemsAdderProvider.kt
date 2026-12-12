package dev.roxandi.manna.bridge.itemsadder

import dev.lone.itemsadder.api.CustomStack
import dev.roxandi.manna.api.provider.ItemProvider
import org.bukkit.inventory.ItemStack

/** Resolves `itemsadder:<namespace>:<id>` through the installed ItemsAdder plugin. */
public class ItemsAdderProvider : ItemProvider {
    override fun create(
        item: String,
        amount: Int,
    ): ItemStack? =
        CustomStack.getInstance(item.removePrefix("itemsadder:"))?.itemStack?.also {
            it.amount = amount.coerceIn(1, it.maxStackSize)
        }

    override fun identify(stack: ItemStack): String? =
        CustomStack.byItemStack(stack)?.let { "itemsadder:${it.namespacedID}" }
}
