// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.discord

import dev.roxandi.manna.testkit.FakeWebhookServer
import dev.roxandi.manna.testkit.FakeWebhookServer.Scenario
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class WebhookQueueTest {
    private lateinit var server: FakeWebhookServer
    private lateinit var queue: WebhookQueue
    private val warnings = CopyOnWriteArrayList<String>()
    private val outcomes = CopyOnWriteArrayList<WebhookOutcome>()

    @BeforeEach
    fun setUp() {
        server = FakeWebhookServer()
        queue = queue(HttpWebhookTransport())
    }

    @AfterEach
    fun tearDown() {
        queue.close()
        server.close()
    }

    private fun queue(transport: WebhookTransport) =
        WebhookQueue(
            transport,
            Executors.newSingleThreadScheduledExecutor(),
            minIntervalMillis = 1,
            retryDelaysMillis = listOf(20, 20, 20),
            warn = { warnings += it },
        )

    private fun job(
        payload: String,
        edit: Boolean = false,
        key: String? = "drop-1:live",
        id: () -> String? = { "1" },
        webhook: String = "events",
    ) = WebhookJob(webhook, server.url(), key, payload, edit, id) { outcomes += it }

    private fun await(done: () -> Boolean) {
        val until = System.currentTimeMillis() + WAIT_MILLIS
        while (!done() && System.currentTimeMillis() < until) Thread.sleep(10)
    }

    @Test
    @Tag("R-DSC-03")
    fun `a send asks for the message id and an edit patches that message`() {
        queue.submit(job("{\"a\":1}"))
        await { outcomes.size == 1 }
        outcomes.single() shouldBe WebhookOutcome.Sent("1")

        queue.submit(job("{\"a\":2}", edit = true))
        await { outcomes.size == 2 }
        val sent = server.requests()
        sent[0].method shouldBe "POST"
        sent[0].path shouldBe "/webhook"
        sent[1].method shouldBe "PATCH"
        sent[1].path shouldBe "/webhook/messages/1"
        sent[1].body shouldBe "{\"a\":2}"
    }

    @Test
    @Tag("R-DSC-03")
    fun `an edit without a message id is sent as a new message`() {
        queue.submit(job("{}", edit = true, id = { null }))
        await { outcomes.size == 1 }
        server.requests().single().method shouldBe "POST"
    }

    @Test
    @Tag("R-DSC-04")
    @Tag("R-DSC-05")
    @Tag("S-13")
    fun `edits wait out a 429 and only the last one is sent`() {
        server.scenario = Scenario.RATE_LIMITED
        queue.submit(job("announce"))
        await { server.requests().isNotEmpty() }
        // The first send is held back by the 429; the edits that pile up behind it merge into the last.
        queue.submit(job("falling", edit = true))
        queue.submit(job("opened", edit = true))
        queue.submit(job("final", edit = true))
        server.scenario = Scenario.OK
        await { outcomes.size == 4 }

        outcomes.count { it == WebhookOutcome.Superseded } shouldBe 2
        server.requests().map { it.body }.filter { it != "announce" } shouldBe listOf("final")
        server.requests().map { it.body } shouldContain "announce"
    }

    @Test
    @Tag("R-DSC-06")
    fun `a 4xx is not retried and is reported without the address`() {
        val transport =
            WebhookTransport {
                _,
                _,
                _,
                ->
                CompletableFuture.completedFuture(WebhookResponse(404, emptyMap(), """{"message":"Unknown Webhook"}"""))
            }
        queue.close()
        queue = queue(transport)
        queue.submit(job("x"))
        await { outcomes.size == 1 }

        outcomes.single() shouldBe WebhookOutcome.Failed("status 404")
        warnings.single() shouldContain "MN-DSC-002"
    }

    @Test
    @Tag("R-DSC-06")
    fun `a dropped connection or a 5xx is retried three times and then given up`() {
        server.scenario = Scenario.DISCONNECT
        queue.submit(job("x"))
        await { outcomes.size == 1 }
        server.requests() shouldHaveSize 4
        (outcomes.single() is WebhookOutcome.Failed) shouldBe true
        warnings.single() shouldContain "after 3 retries"

        outcomes.clear()
        warnings.clear()
        server.clearRequests()
        server.scenario = Scenario.SERVER_ERROR
        queue.submit(job("y"))
        await { outcomes.size == 1 }
        server.requests() shouldHaveSize 4
    }

    @Test
    @Tag("R-DSC-06")
    fun `a retry that works delivers the message once`() {
        server.scenario = Scenario.SERVER_ERROR
        queue.submit(job("x"))
        await { server.requests().size >= 2 }
        server.scenario = Scenario.OK
        await { outcomes.size == 1 }
        outcomes.single() shouldBe WebhookOutcome.Sent("1")
    }

    @Test
    @Tag("R-DSC-05")
    fun `the headers of the rate limit hold the next request back`() {
        val times = CopyOnWriteArrayList<Long>()
        val transport =
            WebhookTransport { _, _, _ ->
                times += System.currentTimeMillis()
                CompletableFuture.completedFuture(
                    WebhookResponse(
                        200,
                        mapOf("x-ratelimit-remaining" to "0", "x-ratelimit-reset-after" to "0.2"),
                        """{"id":"9"}""",
                    ),
                )
            }
        queue.close()
        queue = queue(transport)
        queue.submit(job("a", key = null))
        queue.submit(job("b", key = null))
        await { times.size == 2 }
        (times[1] - times[0] >= 180) shouldBe true
    }

    @Test
    @Tag("R-DSC-07")
    fun `what has not been sent can be read back for the restart`() {
        val gate = CompletableFuture<WebhookResponse>()
        val transport = WebhookTransport { _, _, _ -> gate }
        queue.close()
        queue = queue(transport)
        queue.submit(job("first", key = null))
        queue.submit(job("second", key = null))
        queue.submit(job("third", key = "k"))
        await { queue.pending().size == 2 }
        queue.pending().map { it.payload }.toSet() shouldBe setOf("second", "third")
        gate.complete(WebhookResponse(200, emptyMap(), "{}"))
    }

    @Test
    @Tag("R-DSC-05")
    fun `a 429 is waited out by its header or by a default and then tried again`() {
        val answers =
            ArrayDeque(
                listOf(
                    WebhookResponse(429, mapOf("retry-after" to "0.05"), ""),
                    WebhookResponse(200, emptyMap(), "{}"),
                ),
            )
        queue.close()
        queue = queue(WebhookTransport { _, _, _ -> CompletableFuture.completedFuture(answers.removeFirst()) })
        queue.submit(job("a", key = null))
        await { outcomes.size == 1 }
        outcomes.single() shouldBe WebhookOutcome.Sent(null)
    }

    @Test
    @Tag("R-DSC-06")
    fun `a transport that fails without a message is a retry too`() {
        queue.close()
        queue = queue(WebhookTransport { _, _, _ -> CompletableFuture.failedFuture(IllegalStateException()) })
        queue.submit(job("a", key = null))
        await { outcomes.size == 1 }
        (outcomes.single() as WebhookOutcome.Failed).reason shouldBe "no answer"
    }

    @Test
    @Tag("R-DSC-06")
    fun `the address of a webhook never reaches a warning`() {
        queue.close()
        queue =
            queue(
                WebhookTransport { _, url, _ ->
                    CompletableFuture.failedFuture(
                        IllegalStateException("cannot reach https://discord.com/api/webhooks/1/SECRET"),
                    )
                },
            )
        queue.submit(job("a", key = null))
        await { outcomes.size == 1 }
        warnings.joinToString() shouldContain "webhooks/1/****"
    }

    @Test
    fun `an unreachable server fails the transport and the queue survives`() {
        val dead = FakeWebhookServer().also { it.close() }
        queue.submit(WebhookJob("events", dead.url(), null, "x", false) { outcomes += it })
        await { outcomes.size == 1 }
        (outcomes.single() is WebhookOutcome.Failed) shouldBe true
    }

    private companion object {
        const val WAIT_MILLIS = 5_000L
    }
}
