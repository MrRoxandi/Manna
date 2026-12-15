// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.testkit

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A local HTTP endpoint that answers the way Discord does, for tests of the webhook client.
 *
 * [scenario] picks the answer to the next request; [requests] keeps every request with its body, so a test
 * can check what the client actually sent. Start it on the loopback interface and point the client at [url].
 */
public class FakeWebhookServer : AutoCloseable {
    /** The answer of the next request. */
    public enum class Scenario {
        /** 200 with a message id. */
        OK,

        /** 204 with no body. */
        NO_CONTENT,

        /** 429 with `retry_after` and the `Retry-After` header. */
        RATE_LIMITED,

        /** 500 with an error body. */
        SERVER_ERROR,

        /** The connection is closed without a response. */
        DISCONNECT,
    }

    /** One request as the server saw it. */
    public data class RecordedRequest(
        public val method: String,
        public val path: String,
        public val headers: Map<String, List<String>>,
        public val body: String,
    )

    @Volatile
    public var scenario: Scenario = Scenario.OK

    private val server: HttpServer = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    private val recorded = CopyOnWriteArrayList<RecordedRequest>()

    init {
        server.createContext("/") { exchange -> answer(exchange) }
        server.start()
    }

    public val port: Int
        get() = server.address.port

    /** An absolute URL on this server, such as `http://127.0.0.1:12345/webhook`. */
    public fun url(path: String = "/webhook"): String = "http://127.0.0.1:$port$path"

    /** Every request received so far, oldest first. */
    public fun requests(): List<RecordedRequest> = recorded.toList()

    public fun clearRequests() {
        recorded.clear()
    }

    override fun close() {
        server.stop(0)
    }

    private fun answer(exchange: HttpExchange) {
        val body = exchange.requestBody.use { String(it.readBytes(), Charsets.UTF_8) }
        recorded +=
            RecordedRequest(
                method = exchange.requestMethod,
                path = exchange.requestURI.path,
                headers = exchange.requestHeaders.mapValues { (_, values) -> values.toList() },
                body = body,
            )
        when (scenario) {
            Scenario.OK -> {
                respond(exchange, STATUS_OK, OK_BODY)
            }

            Scenario.NO_CONTENT -> {
                emptyResponse(exchange)
            }

            Scenario.RATE_LIMITED -> {
                exchange.responseHeaders.add("Retry-After", RETRY_AFTER)
                respond(exchange, STATUS_RATE_LIMITED, RATE_LIMITED_BODY)
            }

            Scenario.SERVER_ERROR -> {
                respond(exchange, STATUS_SERVER_ERROR, SERVER_ERROR_BODY)
            }

            Scenario.DISCONNECT -> {
                exchange.close()
            }
        }
    }

    private fun emptyResponse(exchange: HttpExchange) {
        try {
            exchange.sendResponseHeaders(STATUS_NO_CONTENT, -1)
        } finally {
            exchange.close()
        }
    }

    private fun respond(
        exchange: HttpExchange,
        status: Int,
        body: String,
    ) {
        try {
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        } finally {
            exchange.close()
        }
    }

    private companion object {
        const val STATUS_OK = 200
        const val STATUS_NO_CONTENT = 204
        const val STATUS_RATE_LIMITED = 429
        const val STATUS_SERVER_ERROR = 500
        const val RETRY_AFTER = "1"
        const val OK_BODY = """{"id":"1"}"""
        const val RATE_LIMITED_BODY =
            """{"message":"You are being rate limited.","retry_after":1.0,"global":false}"""
        const val SERVER_ERROR_BODY = """{"message":"Internal Server Error","code":0}"""
    }
}
