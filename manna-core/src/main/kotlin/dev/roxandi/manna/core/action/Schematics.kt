// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.action

import dev.roxandi.manna.api.DropScheduler
import dev.roxandi.manna.api.provider.SchematicProvider
import dev.roxandi.manna.core.storage.DropStore
import dev.roxandi.manna.core.storage.SchematicUndo
import dev.roxandi.manna.core.storage.deleteUndo
import dev.roxandi.manna.core.storage.loadUndo
import dev.roxandi.manna.core.storage.saveUndo
import dev.roxandi.manna.core.storage.undoDrops
import org.bukkit.Location
import org.bukkit.Server
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.logging.Level
import java.util.logging.Logger

/** Serialize edits so cleanup cannot overtake a pending snapshot or paste. */
internal class Schematics(
    private val server: Server,
    private val scheduler: DropScheduler,
    private val store: DropStore,
    private val logger: Logger,
    private val provider: () -> SchematicProvider?,
) {
    private var tail = CompletableFuture.completedFuture(Unit)
    private val pending = mutableSetOf<String>()
    private var stopped = false

    fun stop() {
        stopped = true
    }

    fun paste(
        drop: String,
        at: Location,
        file: String,
        undo: Boolean,
    ): CompletableFuture<Unit> {
        if (undo) pending += drop
        return queue {
            async { checkNotNull(provider()) { "No schematic provider" }.load(file) }.thenCompose { edit ->
                val saved =
                    if (undo) {
                        region(at) {
                            SchematicUndo(
                                drop,
                                at.world.uid.toString(),
                                at.blockX,
                                at.blockY,
                                at.blockZ,
                                edit.snapshot(at),
                            )
                        }.thenCompose { row -> store.read { it.saveUndo(row) } }
                    } else {
                        CompletableFuture.completedFuture(Unit)
                    }
                saved.thenCompose { region(at) { edit.paste(at) } }
            }
        }
    }

    fun recover(active: Set<String>): CompletableFuture<Unit> {
        pending += active
        return queue {
            store.read { it.undoDrops() }.thenCompose { drops ->
                (drops - active).fold(CompletableFuture.completedFuture(Unit)) { previous, id ->
                    previous.thenCompose { restore(id) }.exceptionally(::failed)
                }
            }
        }
    }

    fun cleanup(drop: String): CompletableFuture<Unit> = if (pending.remove(drop)) queue { restore(drop) } else tail

    private fun restore(drop: String): CompletableFuture<Unit> =
        store.read { it.loadUndo(drop) }.thenCompose { rows ->
            rows.fold(CompletableFuture.completedFuture(Unit)) { previous, row ->
                previous.thenCompose { restore(row) }
            }
        }

    private fun restore(row: SchematicUndo): CompletableFuture<Unit> =
        async {
            checkNotNull(provider()).decode(row.bytes)
        }.thenCompose { edit ->
            CompletableFuture
                .supplyAsync({
                    val world =
                        checkNotNull(server.getWorld(UUID.fromString(row.world))) { "Missing world ${row.world}" }
                    Location(world, row.x.toDouble(), row.y.toDouble(), row.z.toDouble())
                }, { scheduler.runGlobal(it) })
                .thenCompose { at -> region(at) { edit.paste(at) } }
        }.thenCompose { store.read { it.deleteUndo(row.id) } }

    private fun queue(work: () -> CompletableFuture<Unit>): CompletableFuture<Unit> {
        tail = tail.thenCompose { work() }.exceptionally(::failed)
        return tail
    }

    private fun failed(error: Throwable) {
        logger.log(Level.SEVERE, "Schematic operation failed; pending snapshots retained", error)
    }

    private fun <T> async(task: () -> T) = CompletableFuture.supplyAsync(task) { scheduler.runAsync(it) }

    private fun <T> region(
        at: Location,
        task: () -> T,
    ) = CompletableFuture.supplyAsync({
        check(!stopped) { "Runtime stopped" }
        task()
    }, { scheduler.runAt(at, it) })
}
