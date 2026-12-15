// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The sampler as the server calls it: a future that is not done until the world has answered (R-LOC-02). */
class LocationAsyncTest {
    @Test
    @Tag("R-LOC-02")
    fun `a search waits for a pending surface without blocking the caller`() {
        val harness = Harness()
        harness.terrain.deferred = true

        val outcome = harness.start(harness.area(radius = 0))

        withClue("the surface has not answered yet") {
            outcome.isDone shouldBe false
            harness.terrain.pending.size shouldBe 1
        }
        harness.terrain.deferred = false
        harness.terrain.pending
            .removeFirst()
            .complete(harness.terrain.surfaceAt(0, 0))

        outcome.join() shouldBe
            SamplingOutcome.Found(
                SampledLocation(RecordingTerrain.WORLD, 0, Harness.DEFAULT_HEIGHT + 1, 0, "minecraft:plains"),
            )
    }

    @Test
    @Tag("R-LOC-02")
    fun `a surface completed on another thread finishes the search`() {
        val harness = Harness()
        harness.terrain.deferred = true
        val outcome = harness.start(harness.area(radius = 0))
        val answered = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()

        try {
            executor.execute {
                harness.terrain.deferred = false
                harness.terrain.pending
                    .removeFirst()
                    .complete(harness.terrain.surfaceAt(0, 0))
                answered.countDown()
            }
            answered.await(5, TimeUnit.SECONDS) shouldBe true
            outcome.get(5, TimeUnit.SECONDS).shouldBeInstanceOf<SamplingOutcome.Found>()
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    @Tag("R-LOC-02")
    fun `a pending surface that fails is counted as a chunk and the next attempt goes on`() {
        val harness = Harness()
        harness.terrain.deferred = true

        val outcome = harness.start(harness.area(radius = 0, change = { copy(attempts = 2) }))
        outcome.isDone shouldBe false
        harness.terrain.pending
            .removeFirst()
            .completeExceptionally(IllegalStateException("the chunk went away"))
        outcome.isDone shouldBe false
        harness.terrain.deferred = false
        harness.terrain.pending
            .removeFirst()
            .complete(harness.terrain.surfaceAt(0, 0))

        outcome.get(5, TimeUnit.SECONDS).shouldBeInstanceOf<SamplingOutcome.Found>()
    }

    @Test
    @Tag("R-LOC-02")
    fun `a lost chunk is neither a passed nor a refused column`() {
        val harness = Harness()
        harness.terrain.failures += "surface"

        val failed =
            harness
                .sample(harness.area(radius = 0, change = { copy(attempts = 1) }))
                .shouldBeInstanceOf<SamplingOutcome.Failed>()

        withClue("a failed query is its own reason: ${failed.report.reasons}") {
            failed.report.counters[RejectionReason.CHUNK] shouldBe 1
            failed.report.counters[RejectionReason.BLOCK] shouldBe 0
            failed.report.counters[RejectionReason.BIOME] shouldBe 0
        }
    }

    @Test
    @Tag("R-LOC-01")
    fun `a query that throws an error is not turned into a missing answer`() {
        val failed = CompletableFuture<String>().apply { completeExceptionally(OutOfMemoryError("no memory")) }

        val thrown = runCatching { failed.guard().join() }.exceptionOrNull()

        thrown.shouldBeInstanceOf<CompletionException>().cause.shouldBeInstanceOf<OutOfMemoryError>()
    }

    @Test
    @Tag("R-LOC-01")
    fun `a query that throws an exception is a missing answer`() {
        val failed = CompletableFuture.failedFuture<String>(IllegalStateException("the bridge threw"))

        failed.guard().join() shouldBe null
    }
}
