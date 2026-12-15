// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.discord

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class DiscordJsonTest {
    private val full =
        DiscordMessage(
            content = "Cargo falls",
            username = "Manna",
            avatarUrl = "https://example.com/a.png",
            embed =
                Embed(
                    title = "Rare \"cargo\"",
                    description = "line one\nline two",
                    color = 0xFF9F1A,
                    url = "https://map.example.com/#world:1:64:2",
                    thumbnail = "https://example.com/t.png",
                    image = "https://example.com/i.png",
                    fields = listOf(EmbedField("Place", "north, ~1200", true), EmbedField("Status", "Open")),
                    footer = "Manna · rare-1",
                    timestamp = "2026-12-12T10:00:00Z",
                ),
            mentionRoles = listOf("123456789012345678"),
        )

    @Test
    @Tag("R-DSC-02")
    fun `the request body is the golden JSON`() {
        DiscordJson.write(DiscordJson.fit(full)) shouldBe
            """{"content":"Cargo falls","username":"Manna","avatar_url":"https://example.com/a.png",""" +
            """"embeds":[{"title":"Rare \"cargo\"","description":"line one\nline two","color":16752410,""" +
            """"url":"https://map.example.com/#world:1:64:2","thumbnail":{"url":"https://example.com/t.png"},""" +
            """"image":{"url":"https://example.com/i.png"},"fields":[{"name":"Place","value":"north, ~1200",""" +
            """"inline":true},{"name":"Status","value":"Open","inline":false}],"footer":{"text":"Manna · rare-1"},""" +
            """"timestamp":"2026-12-12T10:00:00Z"}],"allowed_mentions":{"parse":[],"roles":["123456789012345678"]}}"""
    }

    @Test
    @Tag("R-DSC-08")
    fun `nobody is pinged by the text, only the roles of the message`() {
        val body = DiscordJson.write(DiscordMessage(content = "@everyone @here <@&1>"))
        body shouldContain """"allowed_mentions":{"parse":[],"roles":[]}"""
        body shouldContain "@everyone"
        DiscordJson.write(DiscordMessage(mentionRoles = listOf("7"))) shouldContain """"roles":["7"]"""
    }

    @Test
    @Tag("R-DSC-10")
    fun `texts and fields are cut to the limits with an ellipsis and every cut is reported`() {
        val cuts = mutableListOf<String>()
        val fitted =
            DiscordJson.fit(
                DiscordMessage(
                    content = "c".repeat(2100),
                    embed =
                        Embed(
                            title = "t".repeat(300),
                            description = "d",
                            footer = "f".repeat(3000),
                            fields =
                                listOf(EmbedField("n".repeat(300), "v".repeat(1100))) +
                                    (1..29).map { EmbedField("n", "v") },
                        ),
                ),
            ) { cuts += it }

        val embed = checkNotNull(fitted.embed)
        fitted.content?.length shouldBe 2000
        embed.title?.length shouldBe 256
        embed.title?.last() shouldBe '…'
        embed.fields shouldHaveSize 25
        embed.fields
            .first()
            .value.length shouldBe 1024
        (cuts.size > 5) shouldBe true
    }

    @Test
    @Tag("R-DSC-10")
    fun `an embed over 6000 characters gives up its description and then its last fields`() {
        val cuts = mutableListOf<String>()
        val fields = (1..10).map { EmbedField("n", "v".repeat(1000)) }
        val fitted =
            DiscordJson.fit(DiscordMessage(embed = Embed(description = "d".repeat(4000), fields = fields))) {
                cuts +=
                    it
            }
        val embed = fitted.embed!!
        (embed.description!!.length + embed.fields.sumOf { it.name.length + it.value.length } <= 6000) shouldBe true
        cuts.any { it.startsWith("embed:") } shouldBe true
    }

    @Test
    fun `control characters are escaped and an empty message has only the mentions`() {
        DiscordJson.quote("a" + "\t" + "b" + "\u0001" + "\\") shouldBe """"a\tb\u0001\\""""
        DiscordJson.write(DiscordMessage()) shouldNotContain "embeds"
    }

    @Test
    @Tag("R-DSC-01")
    fun `a webhook address is masked in text`() {
        WebhookUrl.mask("POST https://discord.com/api/webhooks/123456/AbC-dEf_123 failed") shouldBe
            "POST https://discord.com/api/webhooks/123456/**** failed"
        WebhookUrl.mask("nothing to hide") shouldBe "nothing to hide"
    }

    @Test
    fun `a field that is not set is left out of the body`() {
        DiscordJson.write(DiscordMessage(embed = Embed(title = "Only"))) shouldBe
            """{"embeds":[{"title":"Only"}],"allowed_mentions":{"parse":[],"roles":[]}}"""
        DiscordJson.write(DiscordMessage(embed = Embed(description = "d", footer = "f"))) shouldBe
            """{"embeds":[{"description":"d","footer":{"text":"f"}}],"allowed_mentions":{"parse":[],"roles":[]}}"""
        val untouched = DiscordMessage(content = "short", embed = Embed(title = "t", description = "d"))
        DiscordJson.fit(untouched) shouldBe untouched
        DiscordJson.fit(DiscordMessage()) shouldBe DiscordMessage()
    }

    @Test
    @Tag("R-DSC-10")
    fun `a long description alone is cut to fit the whole embed`() {
        val cuts = mutableListOf<String>()
        val fitted =
            DiscordJson.fit(
                DiscordMessage(
                    embed = Embed(title = "t".repeat(256), description = "d".repeat(4096), footer = "f".repeat(2000)),
                ),
            ) { cuts += it }
        val embed = checkNotNull(fitted.embed)
        (256 + (embed.description?.length ?: 0) + 2000 <= 6000) shouldBe true
        embed.description?.last() shouldBe '…'
    }
}
