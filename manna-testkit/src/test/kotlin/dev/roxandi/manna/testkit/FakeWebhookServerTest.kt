// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.testkit

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

class FakeWebhookServerTest {
    @Test
    fun `answers 200 and records the request body`() {
        FakeWebhookServer().use { server ->
            server.scenario = FakeWebhookServer.Scenario.OK

            val response = post(server, """{"content":"hello"}""")

            response.statusCode() shouldBe 200
            response.body() shouldContain """"id""""
            val request = server.requests().single()
            request.method shouldBe "POST"
            request.path shouldBe "/webhook"
            request.body shouldBe """{"content":"hello"}"""
        }
    }

    @Test
    fun `answers 204 without a body`() {
        FakeWebhookServer().use { server ->
            server.scenario = FakeWebhookServer.Scenario.NO_CONTENT

            val response = post(server, "{}")

            response.statusCode() shouldBe 204
            response.body() shouldBe ""
            server.requests().single().body shouldBe "{}"
        }
    }

    @Test
    fun `answers 429 with retry_after`() {
        FakeWebhookServer().use { server ->
            server.scenario = FakeWebhookServer.Scenario.RATE_LIMITED

            val response = post(server, "{}")

            response.statusCode() shouldBe 429
            response.headers().firstValue("Retry-After").orElse("") shouldBe "1"
            response.body() shouldContain """"retry_after""""
        }
    }

    @Test
    fun `answers 500 with an error body`() {
        FakeWebhookServer().use { server ->
            server.scenario = FakeWebhookServer.Scenario.SERVER_ERROR

            val response = post(server, "{}")

            response.statusCode() shouldBe 500
            response.body() shouldContain "Internal Server Error"
        }
    }

    @Test
    fun `closes the connection when the scenario says disconnect`() {
        FakeWebhookServer().use { server ->
            server.scenario = FakeWebhookServer.Scenario.DISCONNECT

            shouldThrow<IOException> { post(server, "{}") }
            server.requests().single().body shouldBe "{}"
        }
    }

    private fun post(
        server: FakeWebhookServer,
        body: String,
    ): HttpResponse<String> =
        HttpClient
            .newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build()
            .send(
                HttpRequest
                    .newBuilder(URI.create(server.url()))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build(),
                HttpResponse.BodyHandlers.ofString(),
            )
}
