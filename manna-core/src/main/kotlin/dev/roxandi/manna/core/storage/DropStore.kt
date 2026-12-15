// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.storage

import dev.roxandi.manna.engine.schedule.ScheduleState
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Writes to the [MannaDatabase] on one thread of its own, so the main thread never waits for the disk (ARCHITECTURE
 * section 8) and the writes keep their order. A drop is written at once on a change of phase or a take, and in a
 * batch every `storage.flush` otherwise (R-PERS-01). The methods are called from the main thread.
 */
internal class DropStore(
    private val database: MannaDatabase,
    private val logger: Logger,
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "manna-storage") },
) {
    private val dirty = LinkedHashMap<String, StoredDrop>()
    private val audit = ArrayList<AuditRow>()

    /** Drops waiting for the next batch. */
    val pending: Int get() = dirty.size

    /** Keeps [drop] for the next batch; a later state of the same drop replaces it. */
    fun save(drop: StoredDrop) {
        dirty[drop.state.id] = drop
    }

    /** Writes [drop] now, with everything that waited. */
    fun saveNow(drop: StoredDrop) {
        save(drop)
        flush()
    }

    fun audit(rows: Collection<AuditRow>) {
        audit += rows
    }

    /** Sends the batch to the storage thread. */
    fun flush(): CompletableFuture<Unit> {
        val drops = dirty.values.toList()
        val rows = audit.toList()
        dirty.clear()
        audit.clear()
        if (drops.isEmpty() && rows.isEmpty()) return CompletableFuture.completedFuture(Unit)
        return submit("drops") {
            database.saveDrops(drops)
            database.audit(rows)
        }
    }

    /** Runs [work] on the storage thread after what waits; for writes that are not drops. */
    fun write(
        what: String,
        work: (MannaDatabase) -> Unit,
    ): CompletableFuture<Unit> {
        flush()
        return submit(what) { work(database) }
    }

    fun saveSchedules(states: Map<String, ScheduleState>): CompletableFuture<Unit> =
        submit("schedules") { database.saveSchedules(states) }

    /** Runs [read] on the storage thread. */
    fun <T> read(read: (MannaDatabase) -> T): CompletableFuture<T> =
        CompletableFuture.supplyAsync({ read(database) }, executor)

    /** Writes what waits, then stops the thread, waiting at most [timeoutMillis] (ARCHITECTURE 3.3). */
    fun close(timeoutMillis: Long) {
        flush()
        executor.shutdown()
        if (!executor.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS)) {
            logger.warning("the storage did not finish in $timeoutMillis ms; the last writes may be lost")
            executor.shutdownNow()
        }
        database.close()
    }

    private fun submit(
        what: String,
        work: () -> Unit,
    ): CompletableFuture<Unit> =
        CompletableFuture.runAsync(work, executor).thenApply { }.whenComplete { _, failure ->
            if (failure != null) logger.log(Level.SEVERE, "cannot write $what", failure)
        }
}
