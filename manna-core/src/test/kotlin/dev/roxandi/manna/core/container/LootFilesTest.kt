// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.container

import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.quill.core.ListNode
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.core.YamlLoader
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import net.kyori.adventure.text.Component
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.enchantments.Enchantment
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit

class LootFilesTest {
    @BeforeEach
    fun setUp() {
        MockBukkit.mock()
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun sword(): ItemStack =
        ItemStack(Material.DIAMOND_SWORD, 1).also { stack ->
            stack.editMeta { meta ->
                meta.displayName(Component.text("Blade"))
                meta.lore(listOf(Component.text("sharp")))
                meta.addEnchant(Enchantment.SHARPNESS, 3, true)
                meta.persistentDataContainer.set(NamespacedKey("test", "tag"), PersistentDataType.STRING, "kept")
            }
        }

    private fun entriesOf(text: String): List<MapNode> {
        val root = YamlLoader.load("t.yml", text).root as MapNode
        return (root["pools"] as ListNode).items.flatMap { pool ->
            ((pool as MapNode)["entries"] as ListNode).items.map { it as MapNode }
        }
    }

    @Test
    @Tag("R-CMD-05")
    fun `an item with components survives the file and comes back equal`() {
        val original = sword()
        val text = LootFiles.create("tools", listOf(original, ItemStack(Material.BREAD, 5)))

        val entries = entriesOf(text)
        entries.size shouldBe 2
        val bytes = (entries[0]["bytes"] as ScalarNode).value
        val back = LootItems.decode(bytes).shouldNotBeNull()
        back.isSimilar(original) shouldBe true
        back.itemMeta.persistentDataContainer
            .get(NamespacedKey("test", "tag"), PersistentDataType.STRING) shouldBe "kept"
        (entries[1]["amount"] as ScalarNode).value shouldBe "5"
        text shouldContain "# tools"
    }

    @Test
    @Tag("R-CMD-05")
    fun `an existing file gains a pool and keeps its comments, order and line ends`() {
        val existing =
            listOf(
                "# my table",
                "config-version: 1",
                "rolls: 2",
                "pools:",
                "  # the common pool",
                "  - weight: 5",
                "    entries:",
                "      - { item: minecraft:bread }",
                "",
                "# trailing note",
                "guaranteed: []",
                "",
            ).joinToString("\r\n")

        val text = LootFiles.append(existing, "extra", listOf(ItemStack(Material.BREAD, 2))).shouldNotBeNull()

        text.lines().filter { it.startsWith("#") || it.contains("my table") }.size shouldBe 2
        val lines = text.split("\r\n")
        lines.take(2) shouldBe listOf("# my table", "config-version: 1")
        lines.indexOf("  # extra") shouldBe lines.indexOf("      - { item: minecraft:bread }") + 1
        lines.takeLast(4) shouldBe listOf("", "# trailing note", "guaranteed: []", "")
        text shouldNotContain "\n\n  # extra"
        entriesOf(text).size shouldBe 2
    }

    @Test
    @Tag("R-CMD-05")
    fun `a file without a pools list cannot take a pool, and an empty pool list takes one`() {
        LootFiles.append("rolls: 1\n", null, listOf(ItemStack(Material.BREAD))).shouldBeNull()

        val text = LootFiles.append("pools:\n", null, listOf(ItemStack(Material.BREAD))).shouldNotBeNull()

        entriesOf("rolls: 1\n$text").size shouldBe 1
    }

    @Test
    @Tag("MN-LOOT-002")
    fun `a bytes entry that is no item is found`() {
        LootFiles.undecodable(EXAMPLES_COMPILED.snapshot!!.loot).shouldBeEmpty()
        LootItems.decode("not base64!").shouldBeNull()
        LootItems.decode("AAAA").shouldBeNull()
    }
}
