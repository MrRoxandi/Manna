// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.discord

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.CompletableFuture

/** What a webhook answered. */
public data class WebhookResponse(
    public val status: Int,
    /** Header names in lower case. */
    public val headers: Map<String, String>,
    public val body: String,
)

/** The wire under the queue: one request, one future that fails with the exception of a broken connection. */
public fun interface WebhookTransport {
    public fun execute(
        method: String,
        url: String,
        body: String,
    ): CompletableFuture<WebhookResponse>
}

/** [WebhookTransport] over `java.net.http.HttpClient`; nothing in it blocks a thread of the server. */
public class HttpWebhookTransport(
    private val client: HttpClient =
        HttpClient
            .newBuilder()
            .connectTimeout(
                Duration.ofSeconds(CONNECT_SECONDS),
            ).build(),
) : WebhookTransport {
    override fun execute(
        method: String,
        url: String,
        body: String,
    ): CompletableFuture<WebhookResponse> {
        val request =
            HttpRequest
                .newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(REQUEST_SECONDS))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body))
                .build()
        return client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply { response ->
            WebhookResponse(
                response.statusCode(),
                response
                    .headers()
                    .map()
                    .mapKeys { it.key.lowercase() }
                    .mapValues { it.value.firstOrNull().orEmpty() },
                response.body().orEmpty(),
            )
        }
    }

    private companion object {
        const val CONNECT_SECONDS = 10L
        const val REQUEST_SECONDS = 20L
    }
}
