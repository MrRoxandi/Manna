// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.discord

import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** How a job ended. */
public sealed interface WebhookOutcome {
    /** Delivered; [messageId] is the id Discord gave to a new message. */
    public data class Sent(
        public val messageId: String?,
    ) : WebhookOutcome

    /** Not delivered, after the retries the rules allow (R-DSC-06). */
    public data class Failed(
        public val reason: String,
    ) : WebhookOutcome

    /** A newer edit of the same message took its place in the queue (R-DSC-04). */
    public data object Superseded : WebhookOutcome
}

/**
 * One send or edit of a message. [key] names the message an edit belongs to; [messageId] is asked when the job runs,
 * so an edit queued behind the first send finds the id that send brought (R-DSC-03); without an id an edit is a send.
 */
public class WebhookJob(
    public val webhook: String,
    public val url: String,
    public val key: String?,
    public val payload: String,
    public val edit: Boolean,
    public val messageId: () -> String? = { null },
    public val onDone: (WebhookOutcome) -> Unit = {},
)

/**
 * The queue of the webhooks (R-DSC-04 to R-DSC-06): one request at a time for each webhook, edits of one message
 * merged into the last, the rate limit of Discord and the limit of the config kept, the retries of a broken
 * connection or a 5xx at 2, 4 and 8 seconds, a 4xx dropped with a warning. Everything runs on [executor], one thread,
 * so the game never waits for Discord (R-DSC-06).
 */
public class WebhookQueue(
    private val transport: WebhookTransport,
    private val executor: ScheduledExecutorService,
    /** The shortest pause between two requests of all the webhooks: `discord.rate_limit`. */
    private val minIntervalMillis: Long,
    private val retryDelaysMillis: List<Long> = RETRY_DELAYS,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val warn: (String) -> Unit = {},
) {
    private class Entry(
        val job: WebhookJob,
        val attempt: Int = 0,
    )

    private class Lane {
        val queue = ArrayDeque<Entry>()
        var busy = false
        var readyAt = 0L
    }

    private val lanes = HashMap<String, Lane>()
    private var globalReadyAt = 0L

    /** Queues [job]; never blocks. */
    public fun submit(job: WebhookJob) {
        executor.execute {
            val lane = lanes.getOrPut(job.webhook) { Lane() }
            if (job.edit && job.key != null) {
                val old = lane.queue.filter { it.job.edit && it.job.key == job.key }
                lane.queue.removeAll(old.toSet())
                old.forEach { it.job.onDone(WebhookOutcome.Superseded) }
            }
            lane.queue.addLast(Entry(job))
            pump(lane)
        }
    }

    /** The jobs that wait and have not been tried, for `discord_messages.pending_payload` (R-DSC-07). */
    public fun pending(): List<WebhookJob> =
        executor.submit<List<WebhookJob>> { lanes.values.flatMap { lane -> lane.queue.map { it.job } } }.get()

    /** Stops the thread; what has not been sent is lost unless [pending] was read first. */
    public fun close() {
        executor.shutdown()
        executor.awaitTermination(CLOSE_WAIT_SECONDS, TimeUnit.SECONDS)
    }

    private fun pump(lane: Lane) {
        if (lane.busy || lane.queue.isEmpty()) return
        lane.busy = true
        val now = nowMillis()
        val at = maxOf(now, lane.readyAt, globalReadyAt)
        globalReadyAt = at + minIntervalMillis
        executor.schedule({ run(lane) }, at - now, TimeUnit.MILLISECONDS)
    }

    private fun run(lane: Lane) {
        val entry = lane.queue.removeFirstOrNull()
        if (entry == null) {
            lane.busy = false
            return
        }
        val job = entry.job
        val id = if (job.edit) job.messageId() else null
        val request =
            if (id != null) ("PATCH" to "${job.url}/messages/$id") else ("POST" to "${job.url}?wait=true")
        transport
            .execute(request.first, request.second, job.payload)
            .whenCompleteAsync({ response, failure -> answer(lane, entry, response, failure) }, executor)
    }

    private fun answer(
        lane: Lane,
        entry: Entry,
        response: WebhookResponse?,
        failure: Throwable?,
    ) {
        val job = entry.job
        val status = response?.status
        when {
            status != null && status in OK_RANGE -> {
                val reset = response.headers["x-ratelimit-reset-after"]?.toDoubleOrNull()
                if (response.headers["x-ratelimit-remaining"] == "0" && reset != null) {
                    lane.readyAt = nowMillis() + (reset * MILLIS).toLong()
                }
                finish(lane, job, WebhookOutcome.Sent(ID.find(response.body)?.groupValues?.get(1)))
            }

            status == RATE_LIMITED -> {
                // R-DSC-05: wait what Discord asks and try the same job again; a newer edit may replace it meanwhile.
                val wait = retryAfter(response)
                lane.readyAt = nowMillis() + wait
                lane.queue.addFirst(entry)
                lane.busy = false
                pump(lane)
            }

            status != null && status in CLIENT_ERRORS -> {
                warn("MN-DSC-002: ${job.webhook} answered $status: ${WebhookUrl.mask(response.body).take(BODY_SHOWN)}")
                finish(lane, job, WebhookOutcome.Failed("status $status"))
            }

            else -> {
                retryOrFail(
                    lane,
                    entry,
                    status?.let { "status $it" } ?: WebhookUrl.mask(failure?.message ?: "no answer"),
                )
            }
        }
    }

    private fun retryOrFail(
        lane: Lane,
        entry: Entry,
        reason: String,
    ) {
        val delay = retryDelaysMillis.getOrNull(entry.attempt)
        if (delay == null) {
            warn("MN-DSC-002: ${entry.job.webhook} is unreachable after ${entry.attempt} retries: $reason")
            finish(lane, entry.job, WebhookOutcome.Failed(reason))
        } else {
            lane.readyAt = nowMillis() + delay
            lane.queue.addFirst(Entry(entry.job, entry.attempt + 1))
            lane.busy = false
            pump(lane)
        }
    }

    private fun finish(
        lane: Lane,
        job: WebhookJob,
        outcome: WebhookOutcome,
    ) {
        lane.busy = false
        job.onDone(outcome)
        pump(lane)
    }

    private fun retryAfter(response: WebhookResponse): Long {
        val seconds =
            RETRY_AFTER
                .find(response.body)
                ?.groupValues
                ?.get(1)
                ?.toDoubleOrNull()
                ?: response.headers["retry-after"]?.toDoubleOrNull()
                ?: 1.0
        return (seconds * MILLIS).toLong()
    }

    private companion object {
        val RETRY_DELAYS = listOf(2_000L, 4_000L, 8_000L)
        const val RATE_LIMITED = 429
        const val MILLIS = 1000
        const val BODY_SHOWN = 200
        const val CLOSE_WAIT_SECONDS = 2L
        val OK_RANGE = 200..299
        val CLIENT_ERRORS = 400..499
        val ID = Regex(""""id"\s*:\s*"(\d+)"""")
        val RETRY_AFTER = Regex(""""retry_after"\s*:\s*([0-9.]+)""")
    }
}
