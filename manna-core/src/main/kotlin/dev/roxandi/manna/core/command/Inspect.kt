// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.command

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.runtime.ActiveDrop
import java.time.Instant
import java.util.concurrent.CompletableFuture

/** The read-only commands: `list`, `info`, `log`, `next` (R-DROP-11, R-SCH-08). */
internal class Inspect(
    private val host: CommandHost,
) {
    fun list(): List<String> {
        val drops =
            host.core
                ?.manager
                ?.drops
                .orEmpty()
        return drops.map(::line).ifEmpty { listOf("no active drops") }
    }

    fun packs(): List<String> {
        val packs =
            host.core
                ?.snapshot
                ?.packs
                .orEmpty()
        return packs.map { (id, version) -> listOfNotNull(id, version).joinToString(" ") }.ifEmpty {
            listOf("no content packs")
        }
    }

    fun info(id: String): List<String> {
        val drop = host.core?.manager?.find(DropId(id)) ?: return listOf("no drop $id")
        val state = drop.state
        return listOf(
            line(drop),
            "caller ${drop.caller}, seed ${drop.seed}",
            "since ${Instant.ofEpochMilli(
                state.since,
            )}, deadline ${state.deadline?.let(Instant::ofEpochMilli) ?: "none"}",
            "viewers ${state.viewers.sorted()}, opener ${state.opener ?: "none"}",
            "loot ${drop.loot?.items?.size ?: 0}, taken ${drop.takenBy.size}",
        )
    }

    /** The audit of [id], oldest first (R-DROP-11); read on the storage thread. */
    fun log(id: String): CompletableFuture<List<String>> {
        val core = host.core ?: return CompletableFuture.completedFuture(listOf("Manna is not running"))
        return core.store.read { it.auditOf(id) }.thenApply { rows ->
            rows
                .map {
                    "${Instant.ofEpochMilli(
                        it.at,
                    )} ${it.action} ${it.summary}"
                }.ifEmpty { listOf("no log for $id") }
        }
    }

    /** The takes, refusals and flags of [player] in the last [days] days (R-AUD-04). */
    fun player(
        player: String,
        days: Int,
    ): CompletableFuture<List<String>> {
        val core = host.core ?: return CompletableFuture.completedFuture(listOf("Manna is not running"))
        val since = core.clock.nowMillis - days * MILLIS_PER_DAY
        return core.store.read { it.auditOfPlayer(player, since) }.thenApply { rows ->
            rows
                .map {
                    val flag = if (it.flags.isEmpty()) "" else " [${it.flags}]"
                    "${Instant.ofEpochMilli(it.at)} ${it.dropId} ${it.action} ${it.summary}$flag"
                }.ifEmpty { listOf("no log for $player in $days days") }
        }
    }

    /** The next firing of every schedule that is not paused, the soonest first (R-SCH-08). */
    fun next(): List<String> {
        val states =
            host.core
                ?.schedules
                ?.states
                .orEmpty()
        return states
            .filter { (_, state) -> !state.paused && state.nextAt != null }
            .entries
            .sortedBy { it.value.nextAt }
            .map { (id, state) ->
                "$id at ${Instant.ofEpochMilli(state.nextAt!!)}" +
                    (state.lastPicked?.let { ", last $it" } ?: "")
            }.ifEmpty { listOf("no drop is scheduled") }
    }

    private fun line(drop: ActiveDrop): String {
        val point = drop.point
        return "${drop.id.value} ${drop.type.id} ${drop.state.phase.name.lowercase()} " +
            "${point.world} ${point.x.toInt()} ${point.y.toInt()} ${point.z.toInt()}"
    }
}

private const val MILLIS_PER_DAY = 86_400_000L
