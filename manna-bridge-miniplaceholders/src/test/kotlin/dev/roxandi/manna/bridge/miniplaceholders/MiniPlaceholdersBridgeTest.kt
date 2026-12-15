// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.miniplaceholders

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.placeholder.PlaceholderQuery
import dev.roxandi.manna.api.placeholder.PlaceholderValues
import io.github.miniplaceholders.api.Expansion
import io.github.miniplaceholders.api.MiniPlaceholders
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import net.kyori.adventure.audience.Audience
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.entity.Player
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-BRG-03")
class MiniPlaceholdersBridgeTest {
    private val values =
        PlaceholderValues { key, player ->
            when (key) {
                "next_in" -> "05:00"
                "active_1_name" -> "Common cargo"
                "nearest_distance" -> player?.name
                else -> null
            }
        }
    private val service = mockk<MannaService>(relaxed = true) { every { placeholders } returns values }

    @AfterEach
    fun tearDown() {
        unmockkStatic(MiniPlaceholders::class)
    }

    private fun render(
        text: String,
        resolver: TagResolver,
    ) = PlainTextComponentSerializer.plainText().serialize(MiniMessage.miniMessage().deserialize(text, resolver))

    @Test
    fun `the expansion manna answers the global placeholders and the active drops`() {
        val expansion = expansionOf(service)

        expansion.name() shouldBe "manna"
        val global = expansion.globalPlaceholders()
        render("<manna_next_in>", global) shouldBe "05:00"
        render("<manna_next_type>|<manna_active_count>", global) shouldBe "|"
        render("<manna_active:1:name>", global) shouldBe "Common cargo"
    }

    @Test
    fun `the player placeholders read the audience`() {
        val player = mockk<Player> { every { name } returns "Alex" }
        val expansion = expansionOf(service)

        render("<manna_nearest_distance>", expansion.audiencePlaceholders(player)) shouldBe "Alex"
        render("<manna_nearest_distance>", expansion.audiencePlaceholders(mockk<Audience>())) shouldBe ""
    }

    @Test
    fun `enable registers the expansion and the query, disable withdraws the expansion`() {
        val expansion = mockk<Expansion>(relaxed = true)
        val bridge = MiniPlaceholdersBridge(service) { expansion }
        val query = slot<PlaceholderQuery>()
        every { service.registerPlaceholderQuery(capture(query)) } returns Unit

        bridge.enable()
        verify { expansion.register() }
        query.captured.word shouldBe "placeholder"
        bridge.disable()
        verify { expansion.unregister() }
        bridge.disable()
    }

    @Test
    fun `placeholder reads the text through the resolvers of MiniPlaceholders, with or without a player`() {
        mockkStatic(MiniPlaceholders::class)
        val resolver =
            TagResolver.resolver(
                "manna_next_in",
                net.kyori.adventure.text.minimessage.tag.Tag
                    .preProcessParsed("05:00"),
            )
        every { MiniPlaceholders.getGlobalPlaceholders() } returns resolver
        every { MiniPlaceholders.getAudienceGlobalPlaceholders(any()) } returns resolver

        MiniPlaceholdersBridge.MiniQuery.query("in <manna_next_in>", null) shouldBe "in 05:00"
        MiniPlaceholdersBridge.MiniQuery.query("in <manna_next_in>", mockk<Player>()) shouldBe "in 05:00"
    }
}
