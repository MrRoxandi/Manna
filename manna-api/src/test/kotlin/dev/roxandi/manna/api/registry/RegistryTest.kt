package dev.roxandi.manna.api.registry

import dev.roxandi.manna.api.provider.CarrierType
import dev.roxandi.manna.api.provider.ContainerType
import dev.roxandi.manna.api.provider.ItemProvider
import dev.roxandi.manna.api.provider.LocationProvider
import dev.roxandi.manna.api.provider.LootProvider
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.Test

class RegistryTest {
    private val item =
        object : ItemProvider {
            override fun create(
                item: String,
                amount: Int,
            ): ItemStack? = null

            override fun identify(stack: ItemStack): String? = null
        }

    private val loot =
        object : LootProvider {
            override fun roll(table: String): List<ItemStack> = emptyList()
        }

    @Test
    fun `a registry returns the value registered under an id`() {
        val registry = Registry<String>("thing")
        registry.register("a", "first")

        registry["a"] shouldBe "first"
        registry["b"] shouldBe null
    }

    @Test
    fun `a duplicate id is rejected and the first registration stays`() {
        val registry = Registry<String>("thing")
        registry.register("a", "first")

        val failure = shouldThrow<IllegalArgumentException> { registry.register("a", "second") }

        failure.message shouldBe "Duplicate thing id 'a'"
        registry["a"] shouldBe "first"
    }

    @Test
    fun `a blank id is rejected`() {
        val registry = Registry<String>("thing")

        shouldThrow<IllegalArgumentException> { registry.register(" ", "first") }
    }

    @Test
    fun `every named registry keeps its kind in the duplicate error`() {
        val carriers = Carriers()
        checkDuplicate(carriers, "sky_fall", object : CarrierType {}) shouldBe
            "Duplicate carrier id 'sky_fall'"

        val containers = Containers()
        checkDuplicate(containers, "virtual", object : ContainerType {}) shouldBe
            "Duplicate container id 'virtual'"

        val locations = LocationProviders()
        checkDuplicate(locations, "wilds", object : LocationProvider {}) shouldBe
            "Duplicate location provider id 'wilds'"

        val items = ItemProviders()
        checkDuplicate(items, "vanilla", item) shouldBe "Duplicate item provider id 'vanilla'"

        val loots = LootProviders()
        checkDuplicate(loots, "roseloot", loot) shouldBe "Duplicate loot provider id 'roseloot'"

        items["vanilla"] shouldBe item
        loots["roseloot"] shouldBe loot
    }

    private fun <T> checkDuplicate(
        registry: Registry<T>,
        id: String,
        first: T,
    ): String? {
        registry.register(id, first)
        return shouldThrow<IllegalArgumentException> { registry.register(id, first) }.message
    }
}
