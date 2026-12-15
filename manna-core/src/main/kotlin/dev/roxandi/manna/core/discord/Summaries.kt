// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.discord

import dev.roxandi.manna.core.storage.AuditRow
import dev.roxandi.manna.core.storage.DailyStats
import dev.roxandi.manna.core.storage.DropStore
import dev.roxandi.manna.engine.domain.NotifyTemplate
import dev.roxandi.manna.engine.domain.NotifyType
import dev.roxandi.quill.core.Clock
import java.time.Instant
import java.util.concurrent.CompletableFuture

/**
 * The `discord_summary` templates (R-DSC-09): at each moment of its `cron` a template gets the counts of the drops,
 * the reasons they ended, the five players who took the most and the finds that came once in the period, read from
 * `stats_daily` and `audit`, and goes to its webhook. The next moment is counted from the clock, so a restart does not
 * send a summary twice, and one missed while the server was off is not sent.
 */
internal class Summaries(
    templates: Collection<NotifyTemplate>,
    private val clock: Clock,
    private val store: DropStore,
    private val discord: DiscordNotifier,
) {
    private val summaries = templates.filter { it.type == NotifyType.DISCORD_SUMMARY && it.cron != null }
    private val due = HashMap<String, Long>().also { map -> summaries.forEach { map[it.id] = next(it) } }

    /** Sends the summaries whose moment has come; called once a second. */
    fun tick() {
        val now = clock.nowMillis
        summaries.filter { now >= (due[it.id] ?: Long.MAX_VALUE) }.forEach {
            due[it.id] = next(it)
            send(it)
        }
    }

    /** Reads the period of [template] and sends it; the future ends when the read does. */
    fun send(template: NotifyTemplate): CompletableFuture<Unit> {
        val days = if (template.period == "week") WEEK else 1
        val now = clock.nowMillis
        val since = now - days * MILLIS_PER_DAY
        val firstDay =
            Instant
                .ofEpochMilli(since)
                .atZone(clock.zone)
                .toLocalDate()
                .toString()
        return store
            .read { database -> database.stats().filter { it.day >= firstDay } to database.auditTakes(since) }
            .thenApply { (stats, takes) -> discord.summary(template.id, describe(stats, takes, days)) }
    }

    private fun next(template: NotifyTemplate): Long {
        val cron = checkNotNull(template.cron)
        return cron
            .next(Instant.ofEpochMilli(clock.nowMillis).atZone(clock.zone))
            .toInstant()
            .toEpochMilli()
    }

    companion object {
        private const val WEEK = 7
        private const val MILLIS_PER_DAY = 86_400_000L
        private const val TOP = 5
        private const val NONE = "none"

        /** The `{stats.*}` of a period: [stats] of its days and the takes of the audit in it. */
        fun describe(
            stats: List<DailyStats>,
            takes: List<AuditRow>,
            days: Int,
        ): Map<String, String> {
            val perPlayer = takes.groupingBy { it.player ?: "?" }.eachCount()
            val perItem = takes.groupBy { it.summary.substringBefore(" x") }
            val rare =
                perItem
                    .filterValues { it.size == 1 }
                    .values
                    .map { it.single() }
                    .take(TOP)
            return mapOf(
                "period" to if (days == 1) "day" else "week",
                "spawned" to stats.sumOf { it.spawned }.toString(),
                "looted" to stats.sumOf { it.looted }.toString(),
                "expired" to stats.sumOf { it.expired }.toString(),
                "items" to stats.sumOf { it.itemsTaken }.toString(),
                "reasons" to "looted ${stats.sumOf { it.looted }}, expired ${stats.sumOf { it.expired }}",
                "by_type" to
                    stats
                        .groupBy { it.typeId }
                        .map { (type, rows) -> "$type ${rows.sumOf { it.spawned }}" }
                        .sorted()
                        .joinToString("\n")
                        .ifEmpty { NONE },
                "top_takers" to
                    perPlayer.entries
                        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                        .take(TOP)
                        .joinToString("\n") { "${it.key} ${it.value}" }
                        .ifEmpty { NONE },
                "rare_items" to
                    rare.joinToString("\n") { "${it.player}: ${it.summary}" }.ifEmpty { NONE },
            )
        }
    }
}
