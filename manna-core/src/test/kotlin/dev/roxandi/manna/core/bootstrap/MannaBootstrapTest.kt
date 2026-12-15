// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.bootstrap

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.placeholder.PlaceholderQuery
import dev.roxandi.manna.core.sqlite
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.bukkit.entity.Player
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.plugin.PluginMock
import java.time.Instant

class MannaBootstrapTest {
    private lateinit var server: ServerMock
    private lateinit var plugin: PluginMock

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        plugin = MockBukkit.createMockPlugin("Manna")
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    @Test
    fun `old flares migrate without changing cooldowns or charging players`() {
        val file = plugin.dataFolder.resolve("flares/old.yml")
        file.parentFile.mkdirs()
        file.writeText("config-version: 1\ncooldown: 5m\n")
        migrateFlares(plugin.dataFolder.toPath())
        migrateFlares(plugin.dataFolder.toPath())
        file.readText().trim() shouldBe "config-version: 2\ncooldown: 5m"
    }

    @Test
    fun `enabling publishes the service and disabling withdraws it`() {
        val bootstrap = MannaBootstrap(plugin)

        assertDoesNotThrow { bootstrap.enable() }
        service().shouldNotBeNull()
        assertDoesNotThrow { bootstrap.disable() }
        server.servicesManager.load(MannaService::class.java) shouldBe null
    }

    @Test
    fun `the service exposes one empty registry per extension point`() {
        MannaBootstrap(plugin).enable()
        val service = service()

        service.containers["virtual"] shouldBe null
        service.locationProviders["wilds"] shouldBe null
        service.itemProviders["vanilla"] shouldBe null
        service.lootProviders["roseloot"] shouldBe null
    }

    @Test
    fun `an announced restart is stored and null clears it`() {
        MannaBootstrap(plugin).enable()
        val services = service() as MannaServices
        val at = Instant.parse("2026-12-11T03:00:00Z")

        services.announceRestart(at)
        services.restartAt shouldBe at
        services.announceRestart(null)
        services.restartAt shouldBe null
    }

    @Test
    fun `disabling twice does not throw`() {
        val bootstrap = MannaBootstrap(plugin)
        bootstrap.enable()

        assertDoesNotThrow {
            bootstrap.disable()
            bootstrap.disable()
        }
        server.servicesManager.load(MannaService::class.java) shouldBe null
    }

    @Test
    @Tag("MN-STO-001")
    fun `a database the plugin cannot migrate disables it and publishes nothing`() {
        plugin.dataFolder.mkdirs()
        sqlite(plugin.dataFolder.toPath()).use { db ->
            transaction(db.database) {
                db.tables.schemaVersion.deleteAll()
                db.tables.schemaVersion.insert { it[version] = 99 }
            }
        }

        val bootstrap = MannaBootstrap(plugin)
        bootstrap.enable()

        plugin.isEnabled shouldBe false
        server.servicesManager.load(MannaService::class.java) shouldBe null
        assertDoesNotThrow { bootstrap.disable() }
    }

    @Test
    @Tag("R-BRG-03")
    fun `the service answers the placeholders while Manna runs and takes the query of a bridge`() {
        val bootstrap = MannaBootstrap(plugin)
        bootstrap.enable()
        val service = service()
        service.placeholders.resolve("active_count", null) shouldBe "0"
        service.registerPlaceholderQuery(
            object : PlaceholderQuery {
                override val word = "papi"

                override fun query(
                    text: String,
                    player: Player?,
                ) = text.uppercase()
            },
        )
        (service as MannaServices).query("papi", "abc", null) shouldBe "ABC"
        service.query("placeholder", "abc", null) shouldBe null

        bootstrap.disable()
        service.placeholders.resolve("active_count", null) shouldBe null
    }

    private fun service(): MannaService =
        server.servicesManager.load(MannaService::class.java) ?: error("MannaService is not registered")
}
