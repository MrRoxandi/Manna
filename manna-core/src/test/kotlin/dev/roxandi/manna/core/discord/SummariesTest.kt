// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.discord

import dev.roxandi.manna.core.RecordingLogger
import dev.roxandi.manna.core.sqlite
import dev.roxandi.manna.core.storage.AuditRow
import dev.roxandi.manna.core.storage.DailyStats
import dev.roxandi.manna.core.storage.DropStore
import dev.roxandi.manna.discord.HttpWebhookTransport
import dev.roxandi.manna.discord.WebhookQueue
import dev.roxandi.manna.engine.domain.DiscordSettings
import dev.roxandi.manna.engine.domain.NotifyTemplate
import dev.roxandi.manna.engine.domain.NotifyType
import dev.roxandi.manna.engine.domain.Secret
import dev.roxandi.manna.testkit.FakeWebhookServer
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.core.YamlLoader
import dev.roxandi.quill.core.value.CronExpr
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.core.value.Rate
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.minutes

class SummariesTest {
    @TempDir
    lateinit var dir: Path

    private val clock = VirtualClock().apply { setZoned(ZonedDateTime.of(2026, 12, 11, 23, 30, 0, 0, ZoneOffset.UTC)) }
    private lateinit var webhook: FakeWebhookServer
    private lateinit var store: DropStore
    private lateinit var discord: DiscordNotifier
    private lateinit var summaries: Summaries

    @BeforeEach
    fun setUp() {
        webhook = FakeWebhookServer()
        store = DropStore(sqlite(dir), RecordingLogger())
        val tree = YamlLoader.load("daily.yml", DAILY).root as MapNode
        val cron = CronExpr.parse("0 0 * * *", SourcePos("test", 1, 1), DiagnosticSink())
        val template = NotifyTemplate("daily", NotifyType.DISCORD_SUMMARY, "events", cron, "day", tree)
        val settings =
            DiscordSettings(
                mapOf("events" to Secret(webhook.url())),
                Rate(1000.0, QDuration(20)),
                QDuration(36_000),
                null,
            )
        val queue =
            WebhookQueue(HttpWebhookTransport(), Executors.newSingleThreadScheduledExecutor(), 1, listOf(20, 20, 20))
        discord = DiscordNotifier(mapOf("daily" to template), settings, clock, { _, _ -> false }, {}, {}, queue)
        summaries = Summaries(listOf(template), clock, store, discord)
    }

    @AfterEach
    fun tearDown() {
        discord.stop()
        store.close(5_000)
        webhook.close()
    }

    private fun await(done: () -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (!done() && System.currentTimeMillis() < until) Thread.sleep(10)
    }

    @Test
    @Tag("R-DSC-09")
    fun `the stats of a period are counted, the takers ranked and the single finds listed`() {
        val takes =
            listOf("Alex" to "minecraft:bread x3", "Alex" to "minecraft:gold_ingot x1", "Steve" to "minecraft:bread x2")
                .mapIndexed { i, (player, item) -> AuditRow("d$i", player, "take", item, i.toLong()) }
        val stats =
            listOf(
                DailyStats("2026-12-11", "common", spawned = 3, looted = 2, expired = 1, itemsTaken = 6),
                DailyStats("2026-12-11", "rare", spawned = 1, looted = 1, itemsTaken = 2),
            )

        Summaries.describe(stats, takes, 1) shouldBe
            mapOf(
                "period" to "day",
                "spawned" to "4",
                "looted" to "3",
                "expired" to "1",
                "items" to "8",
                "reasons" to "looted 3, expired 1",
                "by_type" to "common 3\nrare 1",
                "top_takers" to "Alex 2\nSteve 1",
                "rare_items" to "Alex: minecraft:gold_ingot x1",
            )
        Summaries.describe(emptyList(), emptyList(), 7).getValue("top_takers") shouldBe "none"
    }

    @Test
    @Tag("R-DSC-09")
    @Tag("S-13")
    fun `a summary goes out at its cron moment, once, with the figures of the day`() {
        store.audit(listOf(AuditRow("d1", "Alex", "take", "minecraft:bread x3", clock.nowMillis - 1000)))
        store
            .write("stats") {
                it.addStats(listOf(DailyStats("2026-12-11", "common", spawned = 2, looted = 1, expired = 1)))
            }.get()
        store.flush().get()

        summaries.tick()
        webhook.requests().size shouldBe 0

        clock.advance(31.minutes)
        summaries.tick()
        await { webhook.requests().isNotEmpty() }
        summaries.tick()

        val body = webhook.requests().single().body
        body shouldContain "Drops: 2, looted: 1, expired: 1"
        body shouldContain "Alex 1"
        body shouldNotContain "{stats."
    }

    private companion object {
        val DAILY =
            """
            type: discord_summary
            webhook: events
            cron: "0 0 * * *"
            period: day
            embed:
              title: "Daily summary"
              description: "Drops: {stats.spawned}, looted: {stats.looted}, expired: {stats.expired}"
              fields:
                - { name: "Top takers", value: "{stats.top_takers}" }
            """.trimIndent()
    }
}
