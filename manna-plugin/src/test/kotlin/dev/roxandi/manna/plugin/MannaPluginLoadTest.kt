// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.plugin

import dev.roxandi.manna.api.MannaService
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.bukkit.plugin.PluginDescriptionFile
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock

class MannaPluginLoadTest {
    private lateinit var server: ServerMock

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    @Test
    fun `the plugin enables, publishes the service and withdraws it on disable`() {
        val description = PluginDescriptionFile("Manna", "0.1.0", Mocked::class.java.name)
        val plugin = assertDoesNotThrow { MockBukkit.loadWith(Mocked::class.java, description) }
        plugin.commands().name shouldBe "manna"
        server.servicesManager.load(MannaService::class.java).shouldNotBeNull()

        assertDoesNotThrow { server.pluginManager.disablePlugin(plugin) }
        server.servicesManager.load(MannaService::class.java) shouldBe null
    }

    /** The mock server has no command lifecycle; the tree itself is checked instead. */
    open class Mocked : MannaPlugin() {
        override fun registerCommands() = Unit
    }
}
