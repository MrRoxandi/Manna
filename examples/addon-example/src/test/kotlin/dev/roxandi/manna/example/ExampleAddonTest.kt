// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.example

import dev.roxandi.manna.api.addon.MannaExtension
import dev.roxandi.manna.api.addon.MannaVocabulary
import dev.roxandi.quill.actions.ActionRegistry
import dev.roxandi.quill.expr.ExprScope
import io.kotest.matchers.shouldBe
import org.bukkit.Location
import org.bukkit.plugin.ServicePriority
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock

class ExampleAddonTest {
    private lateinit var server: ServerMock
    private val registered = mutableListOf<MannaExtension>()

    @BeforeEach
    fun start() {
        server = MockBukkit.mock()
        val vocabulary =
            object : MannaVocabulary {
                override val extensions: List<MannaExtension> get() = registered

                override fun add(extension: MannaExtension) {
                    registered += extension
                }

                override fun remove(extension: MannaExtension) {
                    registered -= extension
                }
            }
        server.servicesManager.register(
            MannaVocabulary::class.java,
            vocabulary,
            MockBukkit.createMockPlugin("Manna"),
            ServicePriority.Normal,
        )
    }

    @AfterEach
    fun stop() {
        MockBukkit.unmock()
    }

    private fun load(): MannaExtension {
        MockBukkit.loadSimple(ExampleAddon::class.java).onLoad()
        return registered.first()
    }

    @Test
    fun `the addon registers its words and its carrier`() {
        val extension = load()
        extension.actions(ActionRegistry())
        extension.expressions(ExprScope())

        extension.carriers.getValue("balloon").heightAt(0.0, 20.0) shouldBe -20.0
        extension.carriers.getValue("balloon").heightAt(1.0, 20.0) shouldBe 0.0
    }

    @Test
    fun `the moon is blue on the full moon day`() {
        val world = server.addSimpleWorld("world")
        val extension = load()

        world.fullTime = 0
        extension.value("moon_is_blue", emptyList()) shouldBe true
        world.fullTime = 24_000
        extension.value("moon_is_blue", emptyList()) shouldBe false
        extension.value("another", emptyList()) shouldBe null
    }

    @Test
    fun `confetti handles only its own mechanic`() {
        val extension = load()

        extension.run("sound", emptyMap(), emptyList()) shouldBe false
        extension.run("confetti", mapOf("amount" to 3), listOf("not a place")) shouldBe true
        extension.run("confetti", emptyMap(), listOf(Location(null, 0.0, 0.0, 0.0))) shouldBe true
    }
}
