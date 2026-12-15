// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.placeholderapi

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.placeholder.PlaceholderQuery
import dev.roxandi.manna.api.placeholder.PlaceholderValues
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import io.papermc.paper.plugin.configuration.PluginMeta
import me.clip.placeholderapi.PlaceholderAPI
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-BRG-03")
class PlaceholderApiBridgeTest {
    private val meta =
        mockk<PluginMeta> {
            every { authors } returns listOf("Roxandi")
            every { version } returns "1.2.3"
        }
    private val plugin = mockk<Plugin> { every { pluginMeta } returns meta }
    private val values = PlaceholderValues { key, player -> if (key == "next_in") "05:00" else player?.name }
    private val service = mockk<MannaService>(relaxed = true) { every { placeholders } returns values }

    @AfterEach
    fun tearDown() {
        unmockkStatic(PlaceholderAPI::class)
    }

    @Test
    fun `the expansion is called manna, persists and answers from the values of Manna`() {
        val expansion = MannaExpansion(plugin, service)

        expansion.identifier shouldBe "manna"
        expansion.author shouldBe "Roxandi"
        expansion.version shouldBe "1.2.3"
        expansion.persist() shouldBe true
        expansion.onRequest(null, "next_in") shouldBe "05:00"
        val online = mockk<Player> { every { name } returns "Alex" }
        val offline = mockk<OfflinePlayer> { every { player } returns online }
        expansion.onRequest(offline, "player_looted_today") shouldBe "Alex"
        expansion.onRequest(mockk<OfflinePlayer> { every { player } returns null }, "x") shouldBe null
    }

    @Test
    fun `papi asks PlaceholderAPI to fill the text`() {
        mockkStatic(PlaceholderAPI::class)
        every { PlaceholderAPI.setPlaceholders(any<Player>(), "%a%") } returns "filled"

        PlaceholderApiBridge.PapiQuery.word shouldBe "papi"
        PlaceholderApiBridge.PapiQuery.query("%a%", mockk<Player>()) shouldBe "filled"
    }

    @Test
    fun `enable registers the expansion and the query, disable withdraws the expansion`() {
        val expansion = mockk<MannaExpansion>(relaxed = true)
        val query = slot<PlaceholderQuery>()
        every { service.registerPlaceholderQuery(capture(query)) } returns Unit
        val bridge = PlaceholderApiBridge(plugin, service) { _, _ -> expansion }

        bridge.enable()
        verify { expansion.register() }
        query.captured.word shouldBe "papi"
        bridge.disable()
        verify { expansion.unregister() }
        bridge.disable()
    }
}
