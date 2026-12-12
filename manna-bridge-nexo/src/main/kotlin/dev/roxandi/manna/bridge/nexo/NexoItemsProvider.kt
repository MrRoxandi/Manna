package dev.roxandi.manna.bridge.nexo

import com.nexomc.nexo.api.NexoItems
import dev.roxandi.manna.api.provider.ItemProvider
import org.bukkit.inventory.ItemStack

/** Resolves `nexo:<id>` through the installed Nexo plugin. */
public class NexoItemsProvider internal constructor(
    private val build: (String) -> ItemStack?,
    private val lookup: (ItemStack) -> String?,
) : ItemProvider {
    public constructor() : this({ NexoItems.itemFromId(it)?.build() }, { NexoItems.idFromItem(it) })

    override fun create(
        item: String,
        amount: Int,
    ): ItemStack? = build(item.removePrefix("nexo:"))?.also { it.amount = amount.coerceIn(1, it.maxStackSize) }

    override fun identify(stack: ItemStack): String? = lookup(stack)?.let { "nexo:$it" }
}
